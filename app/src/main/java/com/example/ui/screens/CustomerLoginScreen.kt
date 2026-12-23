package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.IssuedLoginCredentials
import com.example.domain.PharmacyFormatters
import com.example.domain.SubscriptionEngine
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.TealSecondary
import com.example.utils.WhatsAppHelper
import com.example.viewmodel.SubscriptionViewModel

/**
 * Post-activation login gate requiring users to sign in with their uniquely generated
 * Login ID & Password delivered directly to their WhatsApp number.
 */
@Composable
fun CustomerLoginScreen(
    viewModel: SubscriptionViewModel,
    onLoginSuccess: () -> Unit = {},
    onBack: (() -> Unit)? = null,
    onOpenCloudSignIn: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val pendingCreds by viewModel.pendingLoginCredentials.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val isCloudSignedIn by viewModel.isCloudSignedIn.collectAsStateWithLifecycle()
    val cloudUserEmail by viewModel.cloudUserEmail.collectAsStateWithLifecycle()
    val isOnline = remember(isBusy, statusMessage, errorMessage) { viewModel.isOnline() }

    var loginIdInput by remember { mutableStateOf(pendingCreds?.loginId.orEmpty().ifBlank { viewModel.customerLoginId }) }
    var passwordInput by remember { mutableStateOf("") }
    var codeDigitsInput by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var whatsappPhone by remember {
        mutableStateOf(pendingCreds?.customerPhone?.ifBlank { viewModel.customerPhone } ?: viewModel.customerPhone)
    }

    // Pre-fill newly generated credentials if available (strictly no automatic dispatch to WhatsApp)
    LaunchedEffect(pendingCreds?.loginId) {
        val creds = pendingCreds ?: return@LaunchedEffect
        if (creds.loginId.isNotBlank()) {
            loginIdInput = creds.loginId
        }
        if (creds.activationCodeFormatted.isNotBlank()) {
            codeDigitsInput = SubscriptionEngine.sanitizeCodeDigits(creds.activationCodeFormatted).take(18)
        }
        if (whatsappPhone.isBlank() && creds.customerPhone.isNotBlank()) {
            whatsappPhone = creds.customerPhone
        }
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(NavyDeep, NavyPrimary, TealSecondary)
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 18.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (onBack != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = onBack,
                                    modifier = Modifier.testTag("customer_login_top_back_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Back",
                                        tint = Color.White
                                    )
                                }
                            }
                        }
                        Surface(
                            shape = CircleShape,
                            color = Color.White,
                            modifier = Modifier.size(56.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = "Activated Account Login",
                                    tint = NavyPrimary,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                        Text(
                            text = "Sign In to MediCare Pro",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Your plan is activated. Sign in with your synced Login ID, Password, and linked 18-digit activation code. An active internet connection is required during activation and login to keep your account protected.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.88f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isOnline) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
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
                            text = if (isOnline) "Internet connected • Ready for secure verification" else "No internet • Connect to complete activation & sign in",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = if (isOnline) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }

                // Cloud Sign-In Account Banner (ensures users restore/verify with the exact same Google email ID)
                if (onOpenCloudSignIn != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isCloudSignedIn) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        } else {
                            MaterialTheme.colorScheme.tertiaryContainer
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("login_cloud_status_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudDone,
                                contentDescription = "Cloud Account",
                                tint = if (isCloudSignedIn) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                },
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isCloudSignedIn) {
                                        "Cloud Email: ${cloudUserEmail?.ifBlank { "Signed In" } ?: "Signed In"}"
                                    } else {
                                        "Google Cloud Sign-In Required"
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (isCloudSignedIn) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    }
                                )
                                Text(
                                    text = if (isCloudSignedIn) {
                                        "Synced with your Google account for login & plan memory."
                                    } else {
                                        "Sign in with the same email ID used during activation to restore your saved Login ID & plan."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isCloudSignedIn) {
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                    } else {
                                        MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                                    }
                                )
                            }
                            if (isCloudSignedIn) {
                                TextButton(
                                    onClick = onOpenCloudSignIn,
                                    modifier = Modifier.height(48.dp).testTag("login_switch_cloud_btn")
                                ) {
                                    Text("Switch")
                                }
                            } else {
                                Button(
                                    onClick = onOpenCloudSignIn,
                                    modifier = Modifier.height(48.dp).testTag("login_cloud_sign_in_btn")
                                ) {
                                    Text("Sign In")
                                }
                            }
                        }
                    }
                }

                // WhatsApp Delivery Card (visible right after activation while credentials are pending)
                pendingCreds?.let { creds ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Unique Login Details Generated",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = "Plan: ${creds.planName} • Order: ${creds.orderRef}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            OutlinedTextField(
                                value = whatsappPhone,
                                onValueChange = { whatsappPhone = it },
                                label = { Text("WhatsApp Mobile Number") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("login_whatsapp_phone_input")
                            )
                            Button(
                                onClick = {
                                    WhatsAppHelper.sendMessage(
                                        context = context,
                                        rawPhone = whatsappPhone,
                                        message = buildCredentialsWhatsAppMessage(creds),
                                        chooserTitle = "Send Login ID & Password to WhatsApp"
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("send_credentials_whatsapp_btn")
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Send Login ID & Password to WhatsApp")
                            }
                            OutlinedButton(
                                onClick = {
                                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cb?.setPrimaryClip(ClipData.newPlainText("MediCare Login", buildCredentialsWhatsAppMessage(creds)))
                                    Toast.makeText(context, "Login ID & Password copied", Toast.LENGTH_SHORT).show()
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("copy_credentials_btn")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Copy Credentials")
                            }
                        }
                    }
                }

                if (!errorMessage.isNullOrBlank() || !statusMessage.isNullOrBlank()) {
                    val isErr = !errorMessage.isNullOrBlank()
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isErr) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = errorMessage ?: statusMessage.orEmpty(),
                            color = if (isErr) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                // Login Form Card
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = loginIdInput,
                            onValueChange = { loginIdInput = it.uppercase() },
                            label = { Text("Unique Login ID") },
                            placeholder = { Text("MCP-XXXXXX") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMono),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("customer_login_id_input")
                        )
                        OutlinedTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it },
                            label = { Text("Password") },
                            singleLine = true,
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = if (showPassword) "Hide password" else "Show password"
                                    )
                                }
                            },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMono),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("customer_login_password_input")
                        )
                        OutlinedTextField(
                            value = SubscriptionEngine.format18DigitCode(codeDigitsInput),
                            onValueChange = { raw ->
                                codeDigitsInput = SubscriptionEngine.sanitizeCodeDigits(raw).take(18)
                            },
                            label = { Text("Linked 18-Digit Code (Matches Login ID)") },
                            placeholder = { Text("123456-789012-345678") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            supportingText = {
                                Text(
                                    "Enter all 18 digits of your linked activation code (${codeDigitsInput.length} / 18)"
                                )
                            },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("customer_login_code_input")
                        )
                        Button(
                            onClick = {
                                viewModel.loginWithGeneratedCredentials(
                                    loginId = loginIdInput,
                                    password = passwordInput,
                                    activationCode = codeDigitsInput,
                                    onSuccess = onLoginSuccess
                                )
                            },
                            enabled = loginIdInput.isNotBlank() &&
                                passwordInput.isNotBlank() &&
                                codeDigitsInput.length == SubscriptionEngine.UNLOCK_CODE_DIGITS &&
                                !isBusy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("customer_login_submit_btn")
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Verify & Sign In", fontWeight = FontWeight.Bold)
                            }
                        }
                        if (onBack != null) {
                            TextButton(
                                onClick = onBack,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("customer_login_back_btn")
                            ) {
                                Text("Back to Activation / Plans")
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun buildCredentialsWhatsAppMessage(creds: IssuedLoginCredentials): String {
    val expiryText = when {
        creds.isLifetime -> "Lifetime Access (No Expiry)"
        creds.expiresAtMillis > 0L -> PharmacyFormatters.formatDateTime(creds.expiresAtMillis)
        else -> "Active"
    }
    return buildString {
        append("MediCare Pro Login Credentials\n")
        append("Plan: ${creds.planName}\n")
        append("Order ID: ${creds.orderRef}\n")
        append("Valid Until: $expiryText\n\n")
        append("Login ID: ${creds.loginId}\n")
        append("Password: ${creds.rawPassword}\n")
        if (creds.activationCodeFormatted.isNotBlank()) {
            append("Linked 18-Digit Code: ${creds.activationCodeFormatted}\n")
        }
        append("\nKeep these 3 details safe together. Enter them on the MediCare Pro login screen while connected to the internet. Single-device login is enforced — log out from this device before signing in on another phone.")
    }
}
