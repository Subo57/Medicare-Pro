package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.example.data.local.BillingAuthManager
import com.example.ui.theme.LocalSemanticColors
import com.example.utils.GoogleOAuthConfig
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/** Safely unwraps an Activity from a Compose LocalContext. */
internal fun Context?.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Stage7CloudAuthScreen(
    onBack: () -> Unit,
    onAuthChanged: () -> Unit,
    onBeforeSignOut: (suspend () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context.findActivity()
    val scope = rememberCoroutineScope()
    val sem = LocalSemanticColors.current

    val authPrefs = remember {
        context.getSharedPreferences(GoogleOAuthConfig.CLOUD_AUTH_PREFS, Context.MODE_PRIVATE)
    }
    var resolvedEmail by remember {
        mutableStateOf(authPrefs.getString(GoogleOAuthConfig.KEY_VERIFIED_EMAIL, "").orEmpty().trim())
    }
    var isSignedIn by remember { mutableStateOf(resolvedEmail.isNotBlank()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    var webClientId by remember { mutableStateOf(GoogleOAuthConfig.resolveWebClientId(context)) }
    var showOAuthSetup by remember { mutableStateOf(false) }
    var webClientIdInput by remember { mutableStateOf(webClientId) }

    fun persistLocalVerifiedGoogleAccount(tokenCred: GoogleIdTokenCredential, activeClientId: String): String {
        val jwtPair = BillingAuthManager.extractVerifiedEmailFromGoogleIdToken(
            idToken = tokenCred.idToken,
            expectedAudience = activeClientId
        )
        val jwtEmail = jwtPair?.first?.trim().orEmpty()
        val jwtVerified = jwtPair?.second ?: false
        val credIdEmail = tokenCred.id.trim().takeIf { GoogleOAuthConfig.isValidEmail(it) }.orEmpty()
        val bestEmail = jwtEmail.ifBlank { credIdEmail }
        val localUid = "google_" + bestEmail.lowercase().hashCode().toUInt().toString(16)
        if (bestEmail.isNotBlank()) {
            authPrefs.edit()
                .putString(GoogleOAuthConfig.KEY_VERIFIED_EMAIL, bestEmail)
                .putString(GoogleOAuthConfig.KEY_LOCAL_UID, localUid)
                .putBoolean(GoogleOAuthConfig.KEY_EMAIL_VERIFIED, jwtVerified || jwtEmail.isNotBlank())
                .putLong(GoogleOAuthConfig.KEY_SIGNED_IN_AT, System.currentTimeMillis())
                .apply()
            GoogleOAuthConfig.cacheCloudUserEmail(context, localUid, bestEmail)
        }
        return bestEmail
    }

    fun launchInteractiveGoogleSignIn(clientIdOverride: String? = null) {
        if (activity == null) {
            errorMessage = "Unable to launch Google Sign-In from this context."
            return
        }
        val activeClientId = (clientIdOverride ?: webClientId).trim()
        if (!GoogleOAuthConfig.isValidWebClientId(activeClientId)) {
            errorMessage = null
            statusMessage = "Paste your Google OAuth Web Client ID below to connect your Google account for backup."
            showOAuthSetup = true
            return
        }
        scope.launch {
            isLoading = true
            errorMessage = null
            statusMessage = null
            try {
                val cm = CredentialManager.create(context)
                val res = try {
                    val option = GetSignInWithGoogleOption.Builder(activeClientId).build()
                    val req = GetCredentialRequest.Builder().addCredentialOption(option).build()
                    withTimeout(25_000L) {
                        cm.getCredential(activity, req)
                    }
                } catch (c: GetCredentialCancellationException) {
                    throw c
                } catch (t: TimeoutCancellationException) {
                    throw t
                } catch (primaryErr: GetCredentialException) {
                    Log.w(
                        "Stage7CloudAuthScreen",
                        "Primary Sign-In option failed (${primaryErr.javaClass.simpleName}): ${primaryErr.message}; trying GetGoogleIdOption fallback"
                    )
                    val fallbackOpt = GetGoogleIdOption.Builder()
                        .setFilterByAuthorizedAccounts(false)
                        .setServerClientId(activeClientId)
                        .setAutoSelectEnabled(false)
                        .build()
                    val fallbackReq = GetCredentialRequest.Builder().addCredentialOption(fallbackOpt).build()
                    withTimeout(25_000L) {
                        cm.getCredential(activity, fallbackReq)
                    }
                }
                val cred = res.credential
                if (cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val tokenCred = GoogleIdTokenCredential.createFrom(cred.data)
                    val bestEmail = persistLocalVerifiedGoogleAccount(tokenCred, activeClientId)
                    if (bestEmail.isNotBlank()) {
                        resolvedEmail = bestEmail
                        isSignedIn = true
                        statusMessage = "Signed in as $bestEmail"
                        onAuthChanged()
                    } else {
                        errorMessage = "Unable to verify email from Google account."
                    }
                } else {
                    errorMessage = "Unexpected credential type returned by Google."
                }
            } catch (_: TimeoutCancellationException) {
                errorMessage = "Google Sign-In timed out. Please tap Continue with Google to try again."
            } catch (_: GetCredentialCancellationException) {
                statusMessage = null
                errorMessage = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val rawMsg = e.message.orEmpty()
                if (rawMsg.contains("cancel", ignoreCase = true)) {
                    statusMessage = null
                    errorMessage = null
                } else {
                    errorMessage = rawMsg.ifBlank {
                        "Google Sign-In is unavailable on this device. All offline features continue normally."
                    }
                }
            } finally {
                isLoading = false
            }
        }
    }

    fun signOut() {
        scope.launch {
            isLoading = true
            errorMessage = null
            try {
                withContext(NonCancellable) {
                    runCatching {
                        withTimeoutOrNull(2_500L) {
                            onBeforeSignOut?.invoke()
                        }
                    }
                    runCatching { GoogleOAuthConfig.clearCachedCloudUserEmails(context) }
                    runCatching { authPrefs.edit().clear().apply() }
                    runCatching {
                        withTimeoutOrNull(2_500L) {
                            CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
                        }
                    }
                }
                isSignedIn = false
                resolvedEmail = ""
                statusMessage = "Signed out of Google account. Local offline data is preserved."
                onAuthChanged()
            } finally {
                isLoading = false
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Google Account") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("cloud_auth_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        modifier = modifier
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = if (isSignedIn) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = if (isSignedIn) sem.success else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = if (isSignedIn) "Account Connected" else "Optional Google Sign-In",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = if (isSignedIn) {
                            "Signed in as ${resolvedEmail.ifBlank { "Google Account" }}. Google Drive backup is available."
                        } else {
                            "Sign in with Google only if you want to back up your pharmacy data to Google Drive. MediCare Pro works completely offline."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    if (errorMessage != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth().testTag("cloud_auth_error_banner")
                        ) {
                            Text(
                                text = errorMessage!!,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    if (statusMessage != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth().testTag("cloud_auth_status_banner")
                        ) {
                            Text(
                                text = statusMessage!!,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    if (!isSignedIn) {
                        Button(
                            onClick = { launchInteractiveGoogleSignIn() },
                            enabled = !isLoading,
                            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("google_sign_in_button")
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Rounded.VerifiedUser, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (webClientId.isNotBlank()) "Continue with Google"
                                    else "Set Up & Continue with Google"
                                )
                            }
                        }

                        AnimatedVisibility(visible = showOAuthSetup) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Enter your Google Cloud OAuth 2.0 Web Client ID from Google Cloud Console → APIs & Services → Credentials.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedTextField(
                                    value = webClientIdInput,
                                    onValueChange = { webClientIdInput = it },
                                    label = { Text("Google OAuth Web Client ID") },
                                    placeholder = { Text("123456-abc.apps.googleusercontent.com") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Uri,
                                        imeAction = ImeAction.Done
                                    ),
                                    modifier = Modifier.fillMaxWidth().testTag("google_oauth_client_id_input")
                                )
                                OutlinedButton(
                                    onClick = {
                                        GoogleOAuthConfig.saveWebClientId(context, webClientIdInput).fold(
                                            onSuccess = { savedId ->
                                                webClientId = savedId
                                                webClientIdInput = savedId
                                                showOAuthSetup = false
                                                errorMessage = null
                                                statusMessage = "Google OAuth Web Client ID saved."
                                                launchInteractiveGoogleSignIn(clientIdOverride = savedId)
                                            },
                                            onFailure = { err ->
                                                errorMessage = err.message
                                            }
                                        )
                                    },
                                    enabled = !isLoading,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("save_google_oauth_client_id_btn")
                                ) {
                                    Text("Save Client ID & Sign In")
                                }
                            }
                        }
                    } else {
                        Button(
                            onClick = onBack,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cloud_auth_done_btn")
                        ) {
                            Text("Continue")
                        }
                        OutlinedButton(
                            onClick = ::signOut,
                            enabled = !isLoading,
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("google_sign_out_button")
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Signing Out...")
                            } else {
                                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Sign Out")
                            }
                        }
                    }

                    TextButton(
                        onClick = onBack,
                        modifier = Modifier.height(48.dp).testTag("continue_offline_btn")
                    ) {
                        Text("Continue Offline")
                    }
                }
            }
        }
    }
}
