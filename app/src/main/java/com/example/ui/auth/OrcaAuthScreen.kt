package com.example.ui.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.ui.components.AuroraBackground
import com.example.ui.components.ConnectionStatus
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

fun attemptAutoSignIn(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onUnauthenticated: () -> Unit,
    scope: CoroutineScope
) {
    if (Firebase.auth.currentUser != null) {
        onAuthSuccess()
        return
    }
    val activity = context.findActivity() ?: run {
        onUnauthenticated()
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onUnauthenticated()
        return
    }
    val googleIdOption = GetGoogleIdOption.Builder()
        .setFilterByAuthorizedAccounts(true)
        .setServerClientId(clientId)
        .setAutoSelectEnabled(true)
        .build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(googleIdOption)
        .build()
    scope.launch {
        try {
            val cred = credentialManager.getCredential(activity, request).credential
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onUnauthenticated()
            }
        } catch (_: Exception) {
            onUnauthenticated()
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private val HTTP_403_WORD_REGEX = Regex("""\b403\b""")

internal fun sanitizeAuthDetail(rawMessage: String?, errorCode: String? = null): String {
    val cleanRaw = rawMessage
        .orEmpty()
        .replace(Regex("<[^>]*>"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(110)
    val code = errorCode?.trim().orEmpty()
    return when {
        code.isNotBlank() && cleanRaw.isNotBlank() -> "$code • $cleanRaw"
        code.isNotBlank() -> code
        else -> cleanRaw
    }
}

internal fun formatFriendlyAuthError(
    rawMessage: String?,
    isPersian: Boolean,
    errorCode: String? = null,
    isVpnConnected: Boolean = false
): String {
    val msg = rawMessage.orEmpty()
    val lower = "$msg ${errorCode.orEmpty()}".lowercase()
    val detail = sanitizeAuthDetail(rawMessage, errorCode)
    val detailSuffix = if (detail.isNotBlank()) "\n[$detail]" else ""

    return when {
        lower.contains("<!doctype html") ||
            lower.contains("<html") ||
            lower.contains("error 403") ||
            lower.contains("forbidden") ||
            lower.contains("access_denied") ||
            lower.contains("json conversion failed") ||
            lower.contains("api_key_android_app_blocked") ||
            HTTP_403_WORD_REGEX.containsMatchIn(lower) -> {
            if (isVpnConnected) {
                if (isPersian) {
                    "سرور گوگل خطای 403 (محدودیت دسترسی) برگرداند. با وجود اتصال VPN، ممکن است آی‌پی این سرور توسط گوگل مسدود شده باشد یا سرویس Google Play نیاز به تغییر نود داشته باشد؛ سرور دیگری امتحان کنید یا از ورود با کد لایسنس استفاده کنید.$detailSuffix"
                } else {
                    "Google Auth returned HTTP 403 even with VPN connected. This exit node IP may be flagged by Google/Identity API or Play Services OAuth is restricted — try switching to another server or use License Key Login.$detailSuffix"
                }
            } else {
                if (isPersian) {
                    "سرور احراز هویت گوگل خطای محدودیت دسترسی (403) برگرداند. ابتدا گزینه «ادامه بدون ورود (ابتدا اتصال VPN)» را بزنید، VPN را وصل کنید و سپس از تنظیمات وارد حساب گوگل شوید (درخواست‌های ورود به‌صورت خودکار از تونل VPN عبور می‌کنند).$detailSuffix"
                } else {
                    "Google Auth returned HTTP 403 (Access Restricted). Tap 'Continue Offline (Connect VPN First)' below, connect your VPN first, then sign in from Settings (auth requests will route through the VPN tunnel).$detailSuffix"
                }
            }
        }
        lower.contains("developer_error") ||
            lower.contains("12500") ||
            lower.contains("12501") ||
            lower.contains("10:") ||
            lower.contains("sha-1") ||
            lower.contains("sha1") ||
            lower.contains("app_not_authorized") -> {
            if (isPersian) {
                "عدم تطابق امضای SHA-1 یا پیکربندی Google OAuth روی این بیلد. لطفاً بیلد با گواهی ثبت‌شده در Firebase یا ورود با کد لایسنس را استفاده کنید.$detailSuffix"
            } else {
                "Google OAuth configuration / SHA-1 fingerprint mismatch for this build. Use a registered release/debug build or License Key Login.$detailSuffix"
            }
        }
        lower.contains("app check") ||
            lower.contains("recaptcha") ||
            lower.contains("attestation") -> {
            if (isPersian) {
                "تأییدیه امنیتی App Check / reCAPTCHA گوگل انجام نشد. VPN را متصل کرده و دوباره تلاش کنید.$detailSuffix"
            } else {
                "Firebase App Check / reCAPTCHA verification failed. Connect VPN and retry.$detailSuffix"
            }
        }
        lower.contains("unable to resolve host") ||
            lower.contains("failed to connect") ||
            lower.contains("network error") ||
            lower.contains("timeout") -> {
            if (isPersian) {
                "عدم دسترسی به سرورهای گوگل. ابتدا با حالت آفلاین VPN را متصل کنید و سپس از بخش تنظیمات وارد شوید.$detailSuffix"
            } else {
                "Network unreachable for Google Auth. Use Offline Mode below to connect your VPN first, then sign in from Settings.$detailSuffix"
            }
        }
        msg.isBlank() || msg.length <= 3 -> {
            if (isPersian) "ورود با گوگل ناموفق بود. لطفاً دوباره تلاش کنید.$detailSuffix"
            else "Sign in failed. Please try again.$detailSuffix"
        }
        else -> "$msg$detailSuffix"
    }
}

fun onGoogleSignInClicked(
    context: Context,
    credentialManager: CredentialManager,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit,
    scope: CoroutineScope,
    onAuthCancelled: () -> Unit = {},
    isPersian: Boolean = false
) {
    val activity = context.findActivity()
    if (activity == null) {
        onAuthError("Unable to start Google Sign-In: Activity context unavailable")
        return
    }
    val clientId = try {
        context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
        onAuthError("Google Sign-In configuration missing: default_web_client_id not found")
        return
    }
    val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
    val request = GetCredentialRequest.Builder()
        .addCredentialOption(signInOption)
        .build()
    scope.launch {
        try {
            val cred = try {
                credentialManager.getCredential(activity, request).credential
            } catch (cancel: GetCredentialCancellationException) {
                throw cancel
            } catch (primaryErr: GetCredentialException) {
                Log.w("Auth", "Primary GetSignInWithGoogleOption failed (${primaryErr.type}), retrying GetGoogleIdOption fallback", primaryErr)
                val fallbackOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(clientId)
                    .setAutoSelectEnabled(false)
                    .build()
                val fallbackReq = GetCredentialRequest.Builder()
                    .addCredentialOption(fallbackOption)
                    .build()
                credentialManager.getCredential(activity, fallbackReq).credential
            }
            if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
                Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                onAuthSuccess()
            } else {
                onAuthError("Unexpected credential type")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
            onAuthCancelled()
        } catch (e: NoCredentialException) {
            Log.w("Auth", "No Google credentials available: ${e.message}", e)
            onAuthError(
                formatFriendlyAuthError(
                    rawMessage = e.errorMessage?.toString()?.takeIf { it.isNotBlank() }
                        ?: if (isPersian) "حساب گوگلی روی دستگاه یافت نشد." else "No Google account found on device. Please add a Google account and try again.",
                    isPersian = isPersian,
                    errorCode = e.type,
                    isVpnConnected = com.example.service.VpnController.status.value == ConnectionStatus.Connected
                )
            )
        } catch (e: GetCredentialException) {
            Log.e("Auth", "Credential Manager error (${e.type}): ${e.errorMessage}", e)
            onAuthError(
                formatFriendlyAuthError(
                    rawMessage = e.errorMessage?.toString()?.takeIf { it.isNotBlank() } ?: "Google Sign-In error (${e.type})",
                    isPersian = isPersian,
                    errorCode = e.type,
                    isVpnConnected = com.example.service.VpnController.status.value == ConnectionStatus.Connected
                )
            )
        } catch (e: com.google.firebase.auth.FirebaseAuthException) {
            Log.e("Auth", "FirebaseAuthException (${e.errorCode}): ${e.message}", e)
            onAuthError(
                formatFriendlyAuthError(
                    rawMessage = e.localizedMessage ?: e.message,
                    isPersian = isPersian,
                    errorCode = e.errorCode,
                    isVpnConnected = com.example.service.VpnController.status.value == ConnectionStatus.Connected
                )
            )
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In failed", e)
            onAuthError(
                formatFriendlyAuthError(
                    rawMessage = e.localizedMessage ?: e.message,
                    isPersian = isPersian,
                    errorCode = e.javaClass.simpleName,
                    isVpnConnected = com.example.service.VpnController.status.value == ConnectionStatus.Connected
                )
            )
        }
    }
}

fun signOut(
    credentialManager: CredentialManager,
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.w("Auth", "Failed to clear credential state: ${e.message}")
            } finally {
                Firebase.auth.signOut()
                onSignOutComplete()
            }
        }
    }
}

@Composable
fun GoogleSignInButton(
    isPersian: Boolean,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var isLoading by remember { mutableStateOf(false) }

    Button(
        onClick = {
            isLoading = true
            onGoogleSignInClicked(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = {
                    isLoading = false
                    onAuthSuccess()
                },
                onAuthError = { msg ->
                    isLoading = false
                    onAuthError(msg)
                },
                scope = scope,
                onAuthCancelled = { isLoading = false },
                isPersian = isPersian
            )
        },
        enabled = !isLoading,
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .testTag("google_sign_in_button"),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = OrcaTokens.VioletNeon,
            contentColor = Color.White,
            disabledContainerColor = OrcaTokens.VioletNeon.copy(alpha = 0.55f)
        )
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(22.dp),
                color = Color.White,
                strokeWidth = 2.2.dp
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = if (isPersian) "ورود با حساب گوگل" else "Sign in with Google",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun OrcaAuthScreen(
    isPersian: Boolean,
    onToggleLanguage: () -> Unit,
    onAuthSuccess: () -> Unit,
    onContinueOffline: (() -> Unit)? = null,
    onActivateLicense: (suspend (String) -> Result<String>)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var authError by remember { mutableStateOf<String?>(null) }
    var showLicenseDialog by remember { mutableStateOf(false) }
    var isLicenseLoading by remember { mutableStateOf(false) }
    var licenseError by remember { mutableStateOf<String?>(null) }

    if (showLicenseDialog && onActivateLicense != null) {
        LicenseActivationDialog(
            isPersian = isPersian,
            isLoading = isLicenseLoading,
            errorMessage = licenseError,
            onDismiss = { if (!isLicenseLoading) showLicenseDialog = false },
            onActivate = { rawKey ->
                scope.launch {
                    isLicenseLoading = true
                    licenseError = null
                    onActivateLicense(rawKey)
                        .onSuccess {
                            isLicenseLoading = false
                            showLicenseDialog = false
                            onAuthSuccess()
                        }
                        .onFailure { err ->
                            isLicenseLoading = false
                            licenseError = err.localizedMessage
                                ?: if (isPersian) "فعال‌سازی لایسنس ناموفق بود" else "License activation failed"
                        }
                }
            }
        )
    }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = {},
            scope = scope
        )
    }

    AuroraBackground(
        enableAnimation = false,
        connectionStatus = ConnectionStatus.Disconnected
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar with language switcher
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                GlassSurface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(onClick = onToggleLanguage)
                        .testTag("auth_lang_toggle"),
                    shape = RoundedCornerShape(20.dp),
                    tint = OrcaTokens.GlassFillElevated,
                    borderBrush = OrcaTokens.GlassStrokeActive,
                    borderWidth = 1.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Language,
                            contentDescription = stringResource(R.string.pref_language),
                            tint = OrcaTokens.CyanNeon,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isPersian) "فارسی" else "English",
                            style = MaterialTheme.typography.labelMedium,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            // Center hero & feature highlights
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .border(
                            width = 2.dp,
                            brush = Brush.linearGradient(
                                listOf(OrcaTokens.CyanNeon, OrcaTokens.VioletNeon)
                            ),
                            shape = CircleShape
                        )
                        .padding(4.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.orcanet_logo),
                        contentDescription = stringResource(R.string.app_name),
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineLarge,
                    color = OrcaTokens.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (isPersian) {
                        "هسته پیشرفته Xray v26 با همگام‌سازی ابری امن"
                    } else {
                        "Next-Gen Xray v26 VPN with Encrypted Cloud Sync"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = OrcaTokens.TextSecondary,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(26.dp))

                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    tint = OrcaTokens.GlassFillElevated,
                    borderBrush = OrcaTokens.GlassStrokeActive,
                    borderWidth = 1.dp
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        AuthFeatureRow(
                            icon = Icons.Filled.CloudSync,
                            accent = OrcaTokens.CyanNeon,
                            title = if (isPersian) "همگام‌سازی ابری سرورها" else "Cloud Server & Subscription Sync",
                            desc = if (isPersian) "ذخیره خودکار کانفیگ‌ها و سابسکریپشن‌ها روی حساب گوگل شما"
                            else "Sync your Xray nodes and subscriptions across devices via Firestore"
                        )
                        AuthFeatureRow(
                            icon = Icons.Filled.Shield,
                            accent = OrcaTokens.MintNeon,
                            title = if (isPersian) "ایزوله‌سازی کامل و امن" else "Zero-Trust Account Isolation",
                            desc = if (isPersian) "دسترسی تمام داده‌ها منحصراً محدود به حساب گوگل خود شماست"
                            else "Per-user security rules ensure only your account can access your configs"
                        )
                        AuthFeatureRow(
                            icon = Icons.Filled.AutoAwesome,
                            accent = OrcaTokens.VioletElectric,
                            title = if (isPersian) "تحلیل هوشمند با Gemini" else "AI Proxy Security Diagnostics",
                            desc = if (isPersian) "بررسی هوشمند امنیت، پینگ و ریسک نشت پروکسی‌ها"
                            else "Real-time AI audits powered by Firebase AI Logic & App Check"
                        )
                    }
                }
            }

            // Bottom Sign-In Action & Error Box
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (!authError.isNullOrBlank()) {
                    GlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        shape = RoundedCornerShape(16.dp),
                        tint = OrcaTokens.RoseNeon.copy(alpha = 0.14f),
                        borderBrush = OrcaTokens.ErrorStrokeGradient,
                        borderWidth = 1.dp
                    ) {
                        Text(
                            text = authError ?: "",
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.RoseNeon,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                GoogleSignInButton(
                    isPersian = isPersian,
                    onAuthSuccess = {
                        authError = null
                        onAuthSuccess()
                    },
                    onAuthError = { msg ->
                        authError = msg
                    }
                )

                if (onActivateLicense != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            licenseError = null
                            showLicenseDialog = true
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("auth_license_login_button"),
                        shape = RoundedCornerShape(16.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            OrcaTokens.MintNeon.copy(alpha = 0.7f)
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Key,
                            contentDescription = null,
                            tint = OrcaTokens.MintNeon,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isPersian) "ورود با کد لایسنس (بدون جیمیل)" else "Activate with License Key (No Gmail)",
                            style = MaterialTheme.typography.labelLarge,
                            color = OrcaTokens.MintNeon,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (onContinueOffline != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    androidx.compose.material3.OutlinedButton(
                        onClick = onContinueOffline,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("auth_continue_offline_button"),
                        shape = RoundedCornerShape(16.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            OrcaTokens.CyanNeon.copy(alpha = 0.55f)
                        )
                    ) {
                        Text(
                            text = if (isPersian) "ادامه بدون ورود (ابتدا اتصال VPN)" else "Continue Offline (Connect VPN First)",
                            style = MaterialTheme.typography.labelLarge,
                            color = OrcaTokens.CyanNeon,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = if (isPersian) "احراز هویت امن از طریق Google Identity & Firebase"
                    else "Secured by Google Sign-In & Firebase Authentication",
                    style = MaterialTheme.typography.labelSmall,
                    color = OrcaTokens.TextTertiary,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun AuthFeatureRow(
    icon: ImageVector,
    accent: Color,
    title: String,
    desc: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = OrcaTokens.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = OrcaTokens.TextSecondary
            )
        }
    }
}
