package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withStateAtLeast
import kotlinx.coroutines.delay
import com.example.data.local.BillingConfigEntity
import com.example.data.local.SubscriptionPlanEntity
import com.example.domain.PharmacyFormatters
import com.example.domain.SubscriptionEngine
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.TealSecondary
import com.example.utils.BuyerOrderNotificationHelper
import com.example.utils.DeviceTelemetryCollector
import com.example.utils.InstalledUpiAppsHelper
import com.example.utils.UpiQrGenerator
import com.example.utils.WhatsAppHelper
import com.example.viewmodel.SubscriptionViewModel
import java.util.Locale

@Composable
fun SubscriptionLockScreen(
    viewModel: SubscriptionViewModel,
    onOpenCloudSignIn: () -> Unit = {},
    onOpenCustomerLogin: () -> Unit = {},
    onUnlocked: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val config by viewModel.config.collectAsStateWithLifecycle()
    val enabledPlans by viewModel.enabledPlans.collectAsStateWithLifecycle()
    val appState by viewModel.appState.collectAsStateWithLifecycle()
    val activeOrder by viewModel.activeOrder.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val isTrialStatusChecking by viewModel.isTrialStatusChecking.collectAsStateWithLifecycle()
    val isCloudSignedIn by viewModel.isCloudSignedIn.collectAsStateWithLifecycle()
    val cloudUserEmail by viewModel.cloudUserEmail.collectAsStateWithLifecycle()
    val requiresCustomerLogin by viewModel.requiresCustomerLogin.collectAsStateWithLifecycle()
    val showOrderConfirmDialog by viewModel.orderConfirmationDialogVisible.collectAsStateWithLifecycle()
    val isOnline = remember(isBusy, statusMessage, errorMessage) { viewModel.isOnline() }

    val effectiveConfig = config ?: remember { BillingConfigEntity() }
    val visiblePlans = remember(enabledPlans, effectiveConfig.lifetimeEnabled) {
        enabledPlans.filter { !(it.isLifetime && !effectiveConfig.lifetimeEnabled) }
    }

    var selectedPlanId by remember(visiblePlans) {
        mutableStateOf(visiblePlans.firstOrNull()?.id)
    }
    var unlockDigits by remember { mutableStateOf("") }
    val customerName by viewModel.orderDraftName.collectAsStateWithLifecycle()
    val customerPhone by viewModel.orderDraftPhone.collectAsStateWithLifecycle()
    val customerEmail by viewModel.orderDraftEmail.collectAsStateWithLifecycle()
    val customerAddress by viewModel.orderDraftAddress.collectAsStateWithLifecycle()
    var utrInput by remember { mutableStateOf("") }
    var showUtrWhatsAppDialog by remember { mutableStateOf(false) }
    var utrError by remember { mutableStateOf<String?>(null) }
    var showTrialSignInDialog by remember { mutableStateOf(false) }
    var showOrderCloudSignInDialog by remember { mutableStateOf(false) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var phoneError by remember { mutableStateOf<String?>(null) }
    var emailError by remember { mutableStateOf<String?>(null) }
    var addressError by remember { mutableStateOf<String?>(null) }
    var localOrderError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(cloudUserEmail) {
        if (!cloudUserEmail.isNullOrBlank() && customerEmail.isBlank()) {
            viewModel.updateOrderDraftEmail(cloudUserEmail.orEmpty())
        }
    }

    val lockLifecycleOwner = LocalLifecycleOwner.current
    val lockPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
            viewModel.refreshTelemetrySnapshot("LOCATION_GRANTED")
        }
    }

    // Trigger standard OS permission popups directly only after Activity is resumed & settled (prevents MIUI/HyperOS first-launch crash)
    LaunchedEffect(lockLifecycleOwner) {
        val permPrefs = runCatching {
            context.getSharedPreferences("medicare_perm_prompts", Context.MODE_PRIVATE)
        }.getOrNull() ?: return@LaunchedEffect
        val alreadyPrompted = runCatching {
            permPrefs.getBoolean("prompted_lock_perms", false)
        }.getOrDefault(true)
        if (alreadyPrompted) return@LaunchedEffect
        lockLifecycleOwner.lifecycle.withStateAtLeast(Lifecycle.State.RESUMED) {
            // marker only; delay outside withStateAtLeast below
        }
        delay(600L)
        if (!lockLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
        val toRequest = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            runCatching { !BuyerOrderNotificationHelper.areAppNotificationsEnabled(context) }.getOrDefault(false)
        ) {
            toRequest += Manifest.permission.POST_NOTIFICATIONS
        }
        if (runCatching { !DeviceTelemetryCollector.hasCoarseLocationPermission(context) }.getOrDefault(false)) {
            toRequest += Manifest.permission.ACCESS_COARSE_LOCATION
        }
        if (toRequest.isNotEmpty()) {
            val launched = runCatching {
                lockPermLauncher.launch(toRequest.toTypedArray())
                true
            }.getOrDefault(false)
            if (launched) {
                runCatching { permPrefs.edit().putBoolean("prompted_lock_perms", true).apply() }
            }
        } else {
            runCatching { permPrefs.edit().putBoolean("prompted_lock_perms", true).apply() }
        }
    }

    val selectedPlan = remember(visiblePlans, selectedPlanId) {
        visiblePlans.find { it.id == selectedPlanId } ?: visiblePlans.firstOrNull()
    }
    val previewBreakdown = remember(selectedPlan, effectiveConfig.promoEnabled, effectiveConfig.minAmountPaise) {
        selectedPlan?.let {
            SubscriptionEngine.calculateEffectivePrice(it, effectiveConfig.promoEnabled, effectiveConfig.minAmountPaise)
        }
    }
    val currentActiveOrder = activeOrder
    val dynamicQrUri = remember(currentActiveOrder, selectedPlan, previewBreakdown, effectiveConfig.upiId, effectiveConfig.payeeName) {
        when {
            currentActiveOrder != null -> currentActiveOrder.upiUriSnapshot
            selectedPlan != null && previewBreakdown != null && previewBreakdown.exactPayablePaise >= 100L -> {
                runCatching {
                    SubscriptionEngine.buildUpiPaymentUri(
                        upiId = effectiveConfig.upiId,
                        payeeName = effectiveConfig.payeeName,
                        amountPaise = previewBreakdown.exactPayablePaise,
                        orderRef = "PREVIEW-${selectedPlan.planCode}",
                        note = "MediCare Pro ${selectedPlan.name}"
                    )
                }.getOrDefault("")
            }
            else -> ""
        }
    }
    val sanitizedQrUri = remember(dynamicQrUri) {
        InstalledUpiAppsHelper.sanitizeUpiUriForIntent(dynamicQrUri)
    }

    val currentAppState = appState
    var lockExpirySignal by remember(currentAppState?.activeOrderRef, currentAppState?.expiresAtMillis, currentAppState?.isUnlocked, currentAppState?.isFreeTrial) {
        mutableStateOf(System.currentTimeMillis())
    }
    LaunchedEffect(currentAppState?.expiresAtMillis, currentAppState?.isLifetime) {
        val exp = currentAppState?.expiresAtMillis ?: 0L
        if (currentAppState != null && !currentAppState.isLifetime && exp > 0L) {
            val wait = exp - System.currentTimeMillis()
            if (wait > 0L) {
                delay(wait + 150L)
                lockExpirySignal = System.currentTimeMillis()
            }
        }
    }
    val isFreeTrialStillUnexpired = currentAppState != null &&
        currentAppState.isFreeTrial &&
        !currentAppState.isLifetime &&
        currentAppState.expiresAtMillis > lockExpirySignal
    val wasExpired = currentAppState != null &&
        !currentAppState.isUnlocked &&
        !currentAppState.isLifetime &&
        currentAppState.expiresAtMillis in 1L..lockExpirySignal
    val hasPurchasedPaidPlan = currentAppState != null && (
        (!currentAppState.isFreeTrial &&
            currentAppState.activePlanCode.isNotBlank() &&
            !currentAppState.activePlanCode.equals("FREE_TRIAL", ignoreCase = true)) ||
            (currentAppState.activeOrderRef.isNotBlank() &&
                !currentAppState.activeOrderRef.startsWith("TRIAL-", ignoreCase = true))
        ) || viewModel.customerLoginId.isNotBlank()
    val trialAlreadyUsed = currentAppState?.trialUsed == true

    Surface(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .testTag("subscription_lock_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header card (Royal Medical Blue template banner)
                item(key = "header", contentType = "header") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(NavyDeep, NavyPrimary, TealSecondary)
                                )
                            )
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color.White,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.Lock,
                                            contentDescription = "App Locked",
                                            tint = NavyPrimary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "MediCare Pro",
                                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White
                                    )
                                    Text(
                                        text = if (wasExpired) "Subscription expired — renew to continue" else "Activate your license to unlock",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (wasExpired) Color(0xFFFECACA) else Color.White.copy(alpha = 0.85f)
                                    )
                                }
                            }
                            IconButton(
                                onClick = onOpenCloudSignIn,
                                modifier = Modifier.testTag("lock_header_cloud_sign_in_btn")
                            ) {
                                Icon(
                                    imageVector = if (isCloudSignedIn) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                                    contentDescription = if (isCloudSignedIn) "Cloud Sync Connected" else "Cloud Sign-In",
                                    tint = if (isCloudSignedIn) Color.White else Color.White.copy(alpha = 0.78f)
                                )
                            }
                        }
                    }
                }

                // Buyer Cloud Sign-In Card: Give access to buyers to cloud sign in to generate order plans they want
                item(key = "buyer_cloud_signin_card", contentType = "card") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isCloudSignedIn) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (isCloudSignedIn) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("buyer_cloud_signin_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.CloudDone,
                                    contentDescription = null,
                                    tint = if (isCloudSignedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = if (isCloudSignedIn) "Buyer Cloud Account Connected" else "Cloud Sign-In: Link Your Account",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (isCloudSignedIn) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = if (isCloudSignedIn) {
                                    val emailDisplay = cloudUserEmail?.takeIf { it.isNotBlank() } ?: "Google Account"
                                    "Signed in as $emailDisplay • You can now select any plan below and generate your order. Your approved license and login credentials will link directly to this email."
                                } else {
                                    "Sign in with your Google account to browse and generate any subscription plan you want. After purchase approval, your license and 18-digit code link automatically to your account."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isCloudSignedIn) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!isCloudSignedIn) {
                                Button(
                                    onClick = onOpenCloudSignIn,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("buyer_connect_google_btn")
                                ) {
                                    Icon(Icons.Rounded.CloudDone, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Sign In with Google", maxLines = 1)
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = cloudUserEmail.orEmpty(),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontFamily = JetBrainsMono),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    OutlinedButton(
                                        onClick = onOpenCloudSignIn,
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.height(36.dp).testTag("buyer_switch_google_account_btn")
                                    ) {
                                        Text("Switch Account", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }

                // Logged-out old user notice — keeps user on Plans screen with quick Login button
                if (!wasExpired && appState?.isUnlocked == true && requiresCustomerLogin) {
                    item(key = "signed_out_notice_banner", contentType = "banner") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth().testTag("signed_out_plans_banner")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Signed Out (${appState?.activePlanName.orEmpty().ifBlank { "Active Plan" }})",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = if (hasPurchasedPaidPlan || trialAlreadyUsed) {
                                        "You can sign back in with your Login ID, Password & 18-digit code, or choose a plan below."
                                    } else {
                                        "You can sign back in with your Login ID, Password & 18-digit code, try the 1-Day Free Trial, or choose a plan below."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Button(
                                    onClick = onOpenCustomerLogin,
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("signed_out_go_login_btn")
                                ) {
                                    Text("Sign In with Login ID & 18-Digit Code", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                // Expired banner — clearly instructs buyer to renew plan with activation code box below
                if (wasExpired) {
                    item(key = "expired_banner", contentType = "banner") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth().testTag("expired_renew_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Rounded.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Plan Expired — Renew Your Plan",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        text = if (currentAppState.isFreeTrial) {
                                            "Your free trial has ended. Please choose a plan below and enter your 18-digit activation code to continue."
                                        } else {
                                            "Your ${currentAppState.activePlanName.ifBlank { "plan" }} has ended. Renew your plan below and enter your new 18-digit activation code in the box below to unlock again."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                            }
                        }
                    }
                }

                // Active internet requirement banner (protects against scammers / offline tampering)
                item(key = "online_guard_banner", contentType = "banner") {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isOnline) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth().testTag("lock_online_status_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isOnline) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                                contentDescription = null,
                                tint = if (isOnline) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isOnline) {
                                    "Online protection active • Stay connected to the internet until activation completes."
                                } else {
                                    "Internet required • Connect to the internet to place an order, verify your 18-digit code, and sign in."
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                color = if (isOnline) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                // Status / Error Banner (never show "Free trial restored", "License verified online", or premature "free trial ended" banners)
                val visibleErrorMessage = errorMessage?.takeUnless { msg ->
                    val lower = msg.lowercase(Locale.US)
                    isFreeTrialStillUnexpired &&
                        (lower.contains("free trial has ended") || lower.contains("free trial has expired"))
                }
                val visibleStatusMessage = statusMessage?.takeUnless { msg ->
                    val lower = msg.lowercase(Locale.US)
                    lower.contains("free trial restored") ||
                        lower.contains("license verified online") ||
                        (lower.contains("1-day free trial") && (hasPurchasedPaidPlan || trialAlreadyUsed))
                }
                if (!visibleErrorMessage.isNullOrBlank() || !visibleStatusMessage.isNullOrBlank()) {
                    item(key = "feedback", contentType = "banner") {
                        val isErr = !visibleErrorMessage.isNullOrBlank()
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isErr) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = visibleErrorMessage ?: visibleStatusMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = if (isErr) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                // Prominent 18-Digit Unlock Code Card
                item(key = "unlock_card", contentType = "unlock") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Enter 18-Digit Unlock Code",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                            Text(
                                text = "After completing UPI payment, enter the unique 18-digit activation code received from ${effectiveConfig.payeeName}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = SubscriptionEngine.format18DigitCode(unlockDigits),
                                onValueChange = { raw ->
                                    unlockDigits = SubscriptionEngine.sanitizeCodeDigits(raw).take(18)
                                },
                                label = { Text("18-Digit Code (XXXXXX-XXXXXX-XXXXXX)") },
                                placeholder = { Text("123456-789012-345678") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                textStyle = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = JetBrainsMono,
                                    letterSpacing = 0.8.sp
                                ),
                                supportingText = {
                                    Text("${unlockDigits.length} / 18 digits entered")
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("unlock_code_input")
                            )
                            Button(
                                onClick = {
                                    viewModel.redeemUnlockCode(
                                        rawCode = unlockDigits,
                                        expectedPlanCode = activeOrder?.planCode,
                                        expectedOrderRef = activeOrder?.orderRef,
                                        onUnlocked = onUnlocked
                                    )
                                },
                                enabled = unlockDigits.length == 18 && !isBusy,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("unlock_app_btn")
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Unlock MediCare Pro", fontWeight = FontWeight.Bold)
                                }
                            }
                            OutlinedButton(
                                onClick = onOpenCustomerLogin,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("open_customer_login_btn")
                            ) {
                                Text("Already Activated? Sign In with Login ID")
                            }
                        }
                    }
                }

                // Permanent 1-Day Free Trial Card (hidden for buyers who already bought a plan or used the free trial)
                if (!hasPurchasedPaidPlan && !trialAlreadyUsed) {
                    item(key = "trial_card", contentType = "trial") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("trial_available_card")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = "1-Day Free Trial Available",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        text = when {
                                            isTrialStatusChecking ->
                                                "Checking previous trial & plan period for your Google account..."
                                            isCloudSignedIn -> {
                                                val label = cloudUserEmail?.takeIf { it.isNotBlank() }
                                                if (label != null) "Signed in as $label • One-time trial per account." else "Try all features before purchasing a plan."
                                            }
                                            else ->
                                                "Sign in with Google first to start or restore your free trial."
                                        },
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                Button(
                                    onClick = {
                                        if (isCloudSignedIn) {
                                            viewModel.startFreeTrial(
                                                onUnlocked = onUnlocked,
                                                onRequireCloudSignIn = { showTrialSignInDialog = true }
                                            )
                                        } else {
                                            showTrialSignInDialog = true
                                        }
                                    },
                                    enabled = !isBusy && !isTrialStatusChecking,
                                    modifier = Modifier.height(48.dp).testTag("start_trial_btn")
                                ) {
                                    Text(
                                        when {
                                            isTrialStatusChecking -> "Checking..."
                                            isCloudSignedIn -> "Start Trial"
                                            else -> "Sign In & Try"
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Subscription Plans Section Header
                item(key = "plans_header", contentType = "section_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                "Step 1: Choose Subscription Plan",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                "All prices in INR (₹) • Updated live",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = { viewModel.syncCatalogFromCloud() },
                            modifier = Modifier.testTag("sync_plans_btn")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Latest Prices")
                        }
                    }
                }

                // Plan Cards
                items(
                    items = visiblePlans,
                    key = { "plan_${it.id}" },
                    contentType = { "plan_card" }
                ) { plan ->
                    val breakdown = remember(plan, effectiveConfig.promoEnabled, effectiveConfig.minAmountPaise) {
                        SubscriptionEngine.calculateEffectivePrice(plan, effectiveConfig.promoEnabled, effectiveConfig.minAmountPaise)
                    }
                    val isSelected = selectedPlan?.id == plan.id
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedPlanId = plan.id
                                if (currentActiveOrder != null && currentActiveOrder.planId != plan.id) {
                                    viewModel.clearActiveOrder()
                                }
                            }
                            .testTag("plan_card_${plan.planCode}")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = plan.name,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    if (plan.isLifetime) {
                                        Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                                            Text(
                                                "ONE-TIME",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    } else if (breakdown.isPromoApplied) {
                                        Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                                            Text(
                                                "OFFER",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = if (plan.isLifetime) "Lifetime permanent unlock" else "${plan.durationDays} days validity",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                if (breakdown.isPromoApplied) {
                                    Text(
                                        text = SubscriptionEngine.formatPaiseAsInr(breakdown.originalPaise),
                                        style = MaterialTheme.typography.labelSmall.copy(textDecoration = TextDecoration.LineThrough),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = SubscriptionEngine.formatPaiseAsInr(breakdown.exactPayablePaise),
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = JetBrainsMono
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                // Order Creation & Auto-Renew Option
                item(key = "payment_panel", contentType = "payment_panel") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                "Step 2: Place Your Order",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )

                            // Customer info & Create Order button
                            AnimatedVisibility(visible = activeOrder == null) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!isCloudSignedIn || cloudUserEmail.isNullOrBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.tertiaryContainer,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("order_cloud_signin_required_banner")
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = "Cloud Sign-In Required to Buy a Plan",
                                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                                )
                                                Text(
                                                    text = "Connect your Google email through Cloud Sign-In before generating an order. Orders without a connected email cannot be confirmed.",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                                )
                                                Button(
                                                    onClick = onOpenCloudSignIn,
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(min = 48.dp)
                                                        .testTag("order_connect_cloud_signin_btn")
                                                ) {
                                                    Icon(Icons.Rounded.CloudDone, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    Spacer(Modifier.width(8.dp))
                                                    Text("Connect Email (Cloud Sign-In)")
                                                }
                                            }
                                        }
                                    }
                                    OutlinedTextField(
                                        value = customerName,
                                        onValueChange = {
                                            nameError = null
                                            localOrderError = null
                                            viewModel.updateOrderDraftName(it)
                                        },
                                        label = { Text("Pharmacy / Your Name *") },
                                        singleLine = true,
                                        isError = nameError != null,
                                        supportingText = nameError?.let { msg -> { Text(msg) } },
                                        modifier = Modifier.fillMaxWidth().testTag("order_name_input")
                                    )
                                    OutlinedTextField(
                                        value = customerPhone,
                                        onValueChange = {
                                            phoneError = null
                                            localOrderError = null
                                            viewModel.updateOrderDraftPhone(it)
                                        },
                                        label = { Text("Mobile Number (WhatsApp & Alerts) *") },
                                        singleLine = true,
                                        isError = phoneError != null,
                                        supportingText = phoneError?.let { msg -> { Text(msg) } },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                        modifier = Modifier.fillMaxWidth().testTag("order_phone_input")
                                    )
                                    OutlinedTextField(
                                        value = customerEmail,
                                        onValueChange = {
                                            emailError = null
                                            localOrderError = null
                                            viewModel.updateOrderDraftEmail(it)
                                        },
                                        label = { Text("Email Address (Synced & Recovery) *") },
                                        placeholder = { Text("name@gmail.com") },
                                        singleLine = true,
                                        isError = emailError != null,
                                        supportingText = emailError?.let { msg -> { Text(msg) } },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                        modifier = Modifier.fillMaxWidth().testTag("order_email_input")
                                    )
                                    OutlinedTextField(
                                        value = customerAddress,
                                        onValueChange = {
                                            addressError = null
                                            localOrderError = null
                                            viewModel.updateOrderDraftAddress(it)
                                        },
                                        label = { Text("Address (Pharmacy / Billing Address) *") },
                                        placeholder = { Text("Shop no., street, city, pincode") },
                                        minLines = 2,
                                        maxLines = 3,
                                        isError = addressError != null,
                                        supportingText = addressError?.let { msg -> { Text(msg) } },
                                        modifier = Modifier.fillMaxWidth().testTag("order_address_input")
                                    )
                                    if (!localOrderError.isNullOrBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.errorContainer,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("order_validation_error_banner")
                                        ) {
                                            Text(
                                                text = localOrderError.orEmpty(),
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            val plan = selectedPlan ?: return@Button
                                            if (!isCloudSignedIn || cloudUserEmail.isNullOrBlank()) {
                                                localOrderError = "Please connect your email through Cloud Sign-In (Google) before generating an order."
                                                showOrderCloudSignInDialog = true
                                                return@Button
                                            }
                                            val cleanName = customerName.trim()
                                            val phoneDigits = customerPhone.filter { it.isDigit() }
                                            val cleanEmail = customerEmail.trim()
                                            val cleanAddress = customerAddress.trim()
                                            nameError = when {
                                                cleanName.isBlank() -> "Name is required."
                                                cleanName.length < 2 -> "Enter at least 2 characters."
                                                else -> null
                                            }
                                            phoneError = when {
                                                customerPhone.trim().isBlank() -> "Mobile number is required."
                                                phoneDigits.length < 10 -> "Enter a valid 10-digit mobile number."
                                                else -> null
                                            }
                                            emailError = when {
                                                cleanEmail.isBlank() -> "Email address is required."
                                                !SubscriptionEngine.isValidEmail(cleanEmail) -> "Enter a valid email address."
                                                else -> null
                                            }
                                            addressError = when {
                                                cleanAddress.isBlank() -> "Address is required."
                                                cleanAddress.length < 3 -> "Enter a valid full address."
                                                else -> null
                                            }
                                            val validationErr = SubscriptionEngine.validateOrderInputs(
                                                customerName = customerName,
                                                customerPhone = customerPhone,
                                                customerAddress = customerAddress,
                                                customerEmail = cleanEmail
                                            )
                                            if (validationErr != null) {
                                                localOrderError = validationErr
                                                return@Button
                                            }
                                            localOrderError = null
                                            viewModel.createOrder(
                                                planId = plan.id,
                                                customerName = customerName,
                                                customerPhone = customerPhone,
                                                autoRenewRequested = effectiveConfig.recurringEnabled && plan.isRecurringAllowed,
                                                customerAddress = customerAddress,
                                                customerEmail = cleanEmail
                                            )
                                        },
                                        enabled = selectedPlan != null && !isBusy,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("create_order_btn")
                                    ) {
                                        Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        val amountTxt = previewBreakdown?.let { SubscriptionEngine.formatPaiseAsInr(it.exactPayablePaise) }.orEmpty()
                                        Text("Generate Order ($amountTxt)", textAlign = TextAlign.Center)
                                    }
                                }
                            }

                            // Active order summary badge + WhatsApp order & amount button
                            activeOrder?.let { order ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    "Order ${order.orderRef} • ${SubscriptionEngine.formatPaiseAsInr(order.exactAmountPaise)}",
                                                    style = MaterialTheme.typography.titleSmall.copy(
                                                        fontWeight = FontWeight.Bold,
                                                        fontFamily = JetBrainsMono
                                                    )
                                                )
                                                Text(
                                                    when (order.status) {
                                                        "PENDING_PAYMENT" -> "${order.planName} • Waiting for admin confirmation..."
                                                        "CONFIRMED_FOR_PAYMENT" -> "${order.planName} • Order Confirmed!"
                                                        "REJECTED" -> "${order.planName} • Order Denied"
                                                        else -> "${order.planName} • Status: ${order.status.replace('_', ' ')}"
                                                    },
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                                if (order.customerEmail.isNotBlank()) {
                                                    Text(
                                                        "Email: ${order.customerEmail}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                                    )
                                                }
                                                if (order.customerAddress.isNotBlank()) {
                                                    Text(
                                                        "Address: ${order.customerAddress}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f)
                                                    )
                                                }
                                            }
                                            IconButton(onClick = { copyText(context, "Order ID", order.orderRef) }) {
                                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy Order ID")
                                            }
                                        }
                                        if (order.status in listOf("PENDING_PAYMENT", "CONFIRMED_FOR_PAYMENT", "REJECTED")) {
                                            OutlinedButton(
                                                onClick = { viewModel.showOrderConfirmationDialog() },
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .testTag("view_order_confirmation_status_btn")
                                            ) {
                                                Text(
                                                    when (order.status) {
                                                        "CONFIRMED_FOR_PAYMENT" -> "View Order Confirmed"
                                                        "REJECTED" -> "View Denial Status"
                                                        else -> "View Confirmation Status"
                                                    },
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }
                                        Button(
                                            onClick = {
                                                if (utrInput.isBlank() && order.utrReference.isNotBlank()) {
                                                    utrInput = order.utrReference
                                                }
                                                utrError = null
                                                showUtrWhatsAppDialog = true
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("send_order_whatsapp_btn")
                                        ) {
                                            Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                "Send Order & Amount on WhatsApp",
                                                fontWeight = FontWeight.Bold,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Footer: Cloud Sign-In (separate owner account opens Admin Panel automatically)
                item(key = "footer", contentType = "footer") {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        OutlinedButton(
                            onClick = onOpenCloudSignIn,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp).testTag("lock_cloud_sign_in_btn")
                        ) {
                            Icon(Icons.Rounded.CloudDone, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Cloud Sign-In")
                        }
                        Text(
                            text = "Reinstalled or cleared data? Sign in with Google to restore your active plan & login automatically.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }

    if (showTrialSignInDialog) {
        AlertDialog(
            onDismissRequest = { showTrialSignInDialog = false },
            icon = {
                Icon(
                    Icons.Rounded.CloudDone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text("Cloud Sign-In Required")
            },
            text = {
                Text(
                    "Please sign in with your Google account (Cloud Sign-In) first before starting your 1-day free trial."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showTrialSignInDialog = false
                        onOpenCloudSignIn()
                    },
                    modifier = Modifier.height(48.dp).testTag("trial_dialog_cloud_sign_in_btn")
                ) {
                    Text("Cloud Sign-In")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showTrialSignInDialog = false },
                    modifier = Modifier.height(48.dp).testTag("trial_dialog_cancel_btn")
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showOrderCloudSignInDialog) {
        AlertDialog(
            onDismissRequest = { showOrderCloudSignInDialog = false },
            icon = {
                Icon(
                    Icons.Rounded.CloudDone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            },
            title = {
                Text("Cloud Sign-In Required")
            },
            text = {
                Text(
                    "Please connect your email through Cloud Sign-In (Google) before buying a plan or generating an order."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showOrderCloudSignInDialog = false
                        onOpenCloudSignIn()
                    },
                    modifier = Modifier.height(48.dp).testTag("order_dialog_cloud_sign_in_btn")
                ) {
                    Text("Cloud Sign-In")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showOrderCloudSignInDialog = false },
                    modifier = Modifier.height(48.dp).testTag("order_dialog_cancel_btn")
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Live Order Wait / Confirmed (+ Installed-Only UPI Apps) / Denied Popup Dialog
    val currentOrder = activeOrder
    if (showOrderConfirmDialog && currentOrder != null) {
        when (currentOrder.status) {
            "PENDING_PAYMENT" -> {
                AlertDialog(
                    onDismissRequest = { viewModel.dismissOrderConfirmationDialog() },
                    icon = { CircularProgressIndicator(modifier = Modifier.size(32.dp), strokeWidth = 3.dp) },
                    title = {
                        Text(
                            "Wait for Confirmation",
                            modifier = Modifier.testTag("order_waiting_popup_title")
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Your order ${currentOrder.orderRef} (${currentOrder.planName} • ${SubscriptionEngine.formatPaiseAsInr(currentOrder.exactAmountPaise)}) has been sent to the owner.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "Please wait for confirmation. This popup updates automatically as soon as the admin taps Approve or Deny.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = { viewModel.dismissOrderConfirmationDialog() },
                            modifier = Modifier.height(48.dp).testTag("order_waiting_dismiss_btn")
                        ) {
                            Text("Wait in Background")
                        }
                    }
                )
            }
            "CONFIRMED_FOR_PAYMENT" -> {
                AlertDialog(
                    onDismissRequest = { viewModel.dismissOrderConfirmationDialog() },
                    icon = {
                        Icon(
                            Icons.Rounded.Verified,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    title = {
                        Text(
                            "Your Order is Confirmed!",
                            modifier = Modifier.testTag("order_confirmed_popup_title")
                        )
                    },
                    text = {
                        val orderUpiId = InstalledUpiAppsHelper.extractUpiParam(currentOrder.upiUriSnapshot, "pa")
                            .ifBlank { effectiveConfig.upiId }
                        val orderAmountPlain = SubscriptionEngine.formatPaisePlainForUpi(currentOrder.exactAmountPaise)
                        val orderAmountDisplay = SubscriptionEngine.formatPaiseAsInr(currentOrder.exactAmountPaise)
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
                                        text = "Order ID: ${currentOrder.orderRef}",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = JetBrainsMono
                                        ),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.testTag("order_confirmed_id_text")
                                    )
                                    Text(
                                        text = "${currentOrder.planName} • $orderAmountDisplay",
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
                                    onClick = { copyText(context, "UPI ID", orderUpiId) },
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("dialog_copy_upi_id_btn")
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Copy UPI ID", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = { copyText(context, "Amount", orderAmountPlain) },
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("dialog_copy_amount_btn")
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
                                            upiUri = currentOrder.upiUriSnapshot,
                                            amountLabel = orderAmountDisplay,
                                            fileSuffix = currentOrder.orderRef
                                        )
                                        Toast.makeText(
                                            context,
                                            if (saved) "QR saved to Pictures/MediCarePro." else "Unable to save QR.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("dialog_save_qr_btn")
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Save QR", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = {
                                        InstalledUpiAppsHelper.shareQrBitmap(
                                            context = context,
                                            upiUri = currentOrder.upiUriSnapshot,
                                            amountLabel = orderAmountDisplay,
                                            fileSuffix = currentOrder.orderRef
                                        )
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("dialog_share_qr_btn")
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
                            onClick = { viewModel.dismissOrderConfirmationDialog() },
                            modifier = Modifier.height(48.dp).testTag("order_confirmed_done_btn")
                        ) {
                            Text("Close")
                        }
                    }
                )
            }
            "REJECTED" -> {
                AlertDialog(
                    onDismissRequest = { viewModel.clearActiveOrder() },
                    icon = {
                        Icon(
                            Icons.Rounded.Cancel,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error
                        )
                    },
                    title = {
                        Text(
                            "Order Denied",
                            modifier = Modifier.testTag("order_denied_popup_title")
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Your order has been denied.",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            if (currentOrder.notes.isNotBlank() &&
                                !currentOrder.notes.equals("Your order has been denied.", ignoreCase = true)
                            ) {
                                Text(
                                    text = currentOrder.notes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = { viewModel.clearActiveOrder() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            modifier = Modifier.height(48.dp).testTag("order_denied_ok_btn")
                        ) {
                            Text("OK")
                        }
                    }
                )
            }
        }
    }

    if (showUtrWhatsAppDialog) {
        val currentOrder = activeOrder
        if (currentOrder != null) {
            AlertDialog(
                onDismissRequest = { if (!isBusy) showUtrWhatsAppDialog = false },
                icon = {
                    Icon(
                        Icons.Rounded.Send,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                },
                title = {
                    Text(
                        "Add UTR / UPI Ref. No.",
                        modifier = Modifier.testTag("utr_popup_title")
                    )
                },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Enter your payment UTR / UPI Ref. No. before sending order ${currentOrder.orderRef} on WhatsApp.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = utrInput,
                            onValueChange = {
                                utrInput = it
                                if (utrError != null) utrError = null
                            },
                            label = { Text("UTR / UPI Ref. No.") },
                            singleLine = true,
                            isError = utrError != null,
                            supportingText = {
                                if (utrError != null) {
                                    Text(utrError.orEmpty())
                                } else {
                                    Text("Required (minimum 6 characters)")
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("utr_popup_input")
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val clean = utrInput.trim()
                            when {
                                clean.isEmpty() -> utrError = "Please enter your UTR / UPI Ref. No."
                                clean.length < 6 -> utrError = "Enter a valid UTR / UPI Ref. No. (min 6 characters)."
                                else -> {
                                    utrError = null
                                    viewModel.submitUtr(
                                        orderId = currentOrder.id,
                                        utr = clean,
                                        onSuccess = { savedUtr ->
                                            showUtrWhatsAppDialog = false
                                            val amountText = SubscriptionEngine.formatPaiseAsInr(currentOrder.exactAmountPaise)
                                            val orderUpiId = currentOrder.upiIdSnapshot.ifBlank { effectiveConfig.upiId }
                                            val orderQrLink = InstalledUpiAppsHelper.sanitizeUpiUriForIntent(
                                                currentOrder.upiUriSnapshot.ifBlank { sanitizedQrUri }
                                            )
                                            val msg = buildString {
                                                append("MediCare Pro Subscription Order\n")
                                                append("Order ID: ${currentOrder.orderRef}\n")
                                                append("Plan: ${currentOrder.planName}\n")
                                                append("Exact Amount: $amountText\n")
                                                if (effectiveConfig.payeeName.isNotBlank()) append("Payee: ${effectiveConfig.payeeName}\n")
                                                if (orderUpiId.isNotBlank()) append("UPI ID: $orderUpiId\n")
                                                if (orderQrLink.isNotBlank()) append("UPI QR Link: $orderQrLink\n")
                                                if (currentOrder.customerName.isNotBlank()) append("Name: ${currentOrder.customerName}\n")
                                                if (currentOrder.customerPhone.isNotBlank()) append("Phone: ${currentOrder.customerPhone}\n")
                                                if (currentOrder.customerEmail.isNotBlank()) append("Email: ${currentOrder.customerEmail}\n")
                                                if (currentOrder.customerAddress.isNotBlank()) append("Address: ${currentOrder.customerAddress}\n")
                                                append("Device ID: ${currentOrder.customerDeviceId}")
                                                append("\nUTR / Ref No: $savedUtr")
                                                append("\n\nPlease verify my exact payment and send my unique 18-digit unlock code.")
                                            }
                                            WhatsAppHelper.sendMessage(
                                                context = context,
                                                rawPhone = effectiveConfig.contactPhone,
                                                message = msg,
                                                chooserTitle = "Send Order & Amount on WhatsApp"
                                            )
                                        },
                                        onError = { err -> utrError = err }
                                    )
                                }
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("utr_popup_submit_btn")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text("Submit")
                        }
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showUtrWhatsAppDialog = false },
                        enabled = !isBusy,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("utr_popup_cancel_btn")
                    ) {
                        Text("Cancel")
                    }
                }
            )
        } else {
            showUtrWhatsAppDialog = false
        }
    }
}

private fun copyText(context: Context, label: String, text: String) {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cb.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}
