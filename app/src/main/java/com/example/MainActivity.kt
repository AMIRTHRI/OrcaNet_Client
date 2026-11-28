package com.example

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import com.example.ui.routing.GeoManagementDialog
import androidx.compose.material.icons.automirrored.filled.AltRoute
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.ui.platform.LocalUriHandler
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.engine.CoreManager
import com.example.core.xray.XrayTrafficStats
import com.example.data.ai.ProxyAiService
import com.example.data.license.LicenseActivationService
import com.example.data.license.LicenseManager
import com.example.data.local.OrcaDatabase
import com.example.data.local.ProxyServer
import com.example.data.preferences.OrcaAppSettings
import com.example.data.preferences.OrcaPreferences
import com.example.data.remote.CloudSyncRepository
import com.example.data.repository.ProfileRepository
import com.example.data.repository.ProxyServerRepository
import com.example.data.repository.SubscriptionRepository
import com.example.model.Profile
import com.example.model.ProtocolType
import com.example.model.SecurityType
import com.example.model.Subscription
import com.example.model.TransportType
import com.example.service.OrcaTileService
import com.example.service.VpnController
import com.example.core.network.PingManager
import com.example.ui.admin.AdminPanelDialog
import com.example.ui.auth.GoogleSignInButton
import com.example.ui.auth.LicenseActivationDialog
import com.example.ui.auth.OrcaAuthScreen
import com.example.ui.auth.authStateFlow
import com.example.ui.auth.signOut
import com.example.ui.viewmodel.AdminPanelViewModel
import com.example.ui.viewmodel.CloudSyncViewModel
import com.example.ui.viewmodel.CloudUiState
import com.example.ui.viewmodel.ProxyConnectionUiState
import com.example.ui.viewmodel.ProxyConnectionViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.example.ui.components.AuroraBackground
import com.example.ui.components.ConnectOrb
import com.example.ui.components.ConnectionStatus
import com.example.ui.components.GlassSurface
import com.example.ui.components.DialogSurface
import com.example.ui.components.LiveThroughputSparkline
import com.example.ui.components.QrScannerDialog
import com.example.ui.servers.ProxyAiDiagnosticDialog
import com.example.ui.servers.ServerEditorDialog
import com.example.ui.servers.ServersScreen
import com.example.ui.theme.OrcaTheme
import com.example.ui.theme.OrcaTokens
import com.example.ui.tools.BackupRestoreDialog
import com.example.ui.tools.CoreTestDialog
import com.example.ui.tools.IpLeakInspectorDialog
import com.example.ui.tools.SpeedTestDialog
import androidx.compose.material.icons.automirrored.filled.Rule
import com.example.core.xray.GeoAssetManager
import com.example.ui.routing.AntiDpiSettingsDialog
import com.example.ui.routing.CustomRulesDialog
import com.example.ui.routing.DnsSettingsDialog
import com.example.ui.routing.MultiHopDialog
import com.example.ui.routing.PerAppProxyDialog
import com.example.ui.routing.RouteInspectorCard
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SwapHoriz
import com.example.util.CountryDetector
import com.example.util.QrCodeUtils
import com.example.util.configureAppCheck
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class AppTab {
    Home, Servers, Routing, Tools, Settings
}

class MainActivity : ComponentActivity() {

    companion object {
        const val ACTION_QUICK_CONNECT = "com.example.action.QUICK_CONNECT"
        const val ACTION_AUTO_BEST = "com.example.action.AUTO_BEST"
    }

    private lateinit var database: OrcaDatabase
    private lateinit var profileRepository: ProfileRepository
    private lateinit var subscriptionRepository: SubscriptionRepository
    private lateinit var proxyServerRepository: ProxyServerRepository
    private lateinit var aiService: ProxyAiService
    private lateinit var preferences: OrcaPreferences
    private var pendingShortcutAction by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.example.core.network.OrcaProxySelector.install()
        configureAppCheck(this, intent)
        handleIncomingShortcutIntent(intent)
        enableEdgeToEdge()

        database = OrcaDatabase.getInstance(this)
        profileRepository = ProfileRepository(database)
        subscriptionRepository = SubscriptionRepository(database)
        proxyServerRepository = ProxyServerRepository(database)
        aiService = ProxyAiService()
        preferences = OrcaPreferences(this)

        val firestoreDbId = getString(R.string.firestore_database_id)
        val firestoreInstance = FirebaseFirestore.getInstance(firestoreDbId)
        val licenseActivationService = LicenseActivationService(
            preferences = preferences,
            subscriptionRepository = subscriptionRepository,
            profileRepository = profileRepository,
            cloudRepository = CloudSyncRepository(firestoreInstance)
        )

        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            com.example.core.xray.XrayCoreBridge.initEnvironment(applicationContext)
        }

        setContent {
            val appSettings by preferences.settingsFlow.collectAsStateWithLifecycle(
                initialValue = com.example.data.preferences.OrcaAppSettings()
            )
            val isPersian = appSettings.language == "fa"
            val layoutDirection = if (isPersian) LayoutDirection.Rtl else LayoutDirection.Ltr
            val scope = rememberCoroutineScope()

            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                OrcaTheme(isPersian = isPersian) {
                    val currentUser by Firebase.auth.authStateFlow()
                        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)
                    val user = currentUser
                    var allowOfflineBypass by remember { mutableStateOf(false) }

                    if (user == null && !allowOfflineBypass && !appSettings.activeLicense.isActive) {
                        OrcaAuthScreen(
                            isPersian = isPersian,
                            onToggleLanguage = {
                                scope.launch {
                                    preferences.setLanguage(if (isPersian) "en" else "fa")
                                }
                            },
                            onAuthSuccess = { allowOfflineBypass = false },
                            onContinueOffline = { allowOfflineBypass = true },
                            onActivateLicense = { rawKey ->
                                licenseActivationService.activateLicenseKey(rawKey, isPersian).map { res ->
                                    Toast.makeText(this@MainActivity, res.message, Toast.LENGTH_LONG).show()
                                    res.message
                                }
                            }
                        )
                    } else if (user == null) {
                        OrcaMainScreen(
                            isPersian = isPersian,
                            profileRepository = profileRepository,
                            subscriptionRepository = subscriptionRepository,
                            proxyServerRepository = proxyServerRepository,
                            aiService = aiService,
                            preferences = preferences,
                            cloudSyncViewModel = null,
                            adminPanelViewModel = null,
                            licenseActivationService = licenseActivationService,
                            userDisplayName = if (appSettings.activeLicense.isActive) {
                                appSettings.activeLicense.title.ifBlank { if (isPersian) "کاربر لایسنس" else "Licensed User" }
                            } else {
                                if (isPersian) "کاربر آفلاین" else "Offline Mode"
                            },
                            userEmail = if (appSettings.activeLicense.isActive) appSettings.activeLicense.code else "",
                            isAdmin = false,
                            cloudProfilesState = CloudUiState.Loading,
                            cloudSubsCount = 0,
                            isCloudSyncing = false,
                            syncMessage = null,
                            onSyncCloudNow = {},
                            onSignOut = {
                                allowOfflineBypass = false
                                if (appSettings.activeLicense.isActive) {
                                    scope.launch { preferences.clearActiveLicenseSession() }
                                }
                            },
                            onToggleLanguage = {
                                scope.launch {
                                    preferences.setLanguage(if (isPersian) "en" else "fa")
                                }
                            },
                            shortcutAction = pendingShortcutAction,
                            onShortcutHandled = { pendingShortcutAction = null }
                        )
                    } else {
                        val uid = user.uid
                        key(uid) {
                            val cloudSyncViewModel: CloudSyncViewModel = viewModel(
                                key = uid,
                                factory = viewModelFactory {
                                    initializer {
                                        val app = checkNotNull(this[APPLICATION_KEY]) {
                                            "APPLICATION_KEY missing from CreationExtras"
                                        }
                                        val databaseId = app.getString(R.string.firestore_database_id)
                                        val firestore = FirebaseFirestore.getInstance(databaseId)
                                        CloudSyncViewModel(
                                            cloudRepository = CloudSyncRepository(firestore),
                                            profileRepository = profileRepository,
                                            subscriptionRepository = subscriptionRepository,
                                            currentUserId = uid,
                                            displayName = user.displayName ?: "OrcaNet User",
                                            userEmail = user.email,
                                            preferences = preferences
                                        )
                                    }
                                }
                            )
                            val credentialManager = remember { CredentialManager.create(applicationContext) }
                            val cloudProfilesState by cloudSyncViewModel.cloudProfiles.collectAsStateWithLifecycle()
                            val cloudSubsState by cloudSyncViewModel.cloudSubscriptions.collectAsStateWithLifecycle()
                            val isCloudSyncing by cloudSyncViewModel.isSyncing.collectAsStateWithLifecycle()
                            val syncMessage by cloudSyncViewModel.syncMessage.collectAsStateWithLifecycle()
                            val isAdmin by cloudSyncViewModel.isAdmin.collectAsStateWithLifecycle()
                            val adminPanelViewModel: AdminPanelViewModel? = if (isAdmin) {
                                viewModel(
                                    key = "admin_$uid",
                                    factory = viewModelFactory {
                                        initializer {
                                            val app = checkNotNull(this[APPLICATION_KEY]) {
                                                "APPLICATION_KEY missing from CreationExtras"
                                            }
                                            val dbId = app.getString(R.string.firestore_database_id)
                                            val fs = FirebaseFirestore.getInstance(dbId)
                                            AdminPanelViewModel(
                                                database = database,
                                                preferences = preferences,
                                                cloudRepository = CloudSyncRepository(fs)
                                            )
                                        }
                                    }
                                )
                            } else {
                                null
                            }

                            OrcaMainScreen(
                                isPersian = isPersian,
                                profileRepository = profileRepository,
                                subscriptionRepository = subscriptionRepository,
                                proxyServerRepository = proxyServerRepository,
                                aiService = aiService,
                                preferences = preferences,
                                cloudSyncViewModel = cloudSyncViewModel,
                                adminPanelViewModel = adminPanelViewModel,
                                licenseActivationService = licenseActivationService,
                                userDisplayName = user.displayName ?: "OrcaNet User",
                                userEmail = user.email ?: "",
                                isAdmin = isAdmin,
                                cloudProfilesState = cloudProfilesState,
                                cloudSubsCount = (cloudSubsState as? CloudUiState.Success)?.data?.size ?: 0,
                                isCloudSyncing = isCloudSyncing,
                                syncMessage = syncMessage,
                                onSyncCloudNow = { cloudSyncViewModel.syncBidirectional(isPersian) },
                                onResetLocalToCloudNow = { cloudSyncViewModel.resetLocalToCloud(isPersian) },
                                onSignOut = {
                                    allowOfflineBypass = false
                                    signOut(credentialManager = credentialManager, scope = scope)
                                },
                                onToggleLanguage = {
                                    scope.launch {
                                        preferences.setLanguage(if (isPersian) "en" else "fa")
                                    }
                                },
                                shortcutAction = pendingShortcutAction,
                                onShortcutHandled = { pendingShortcutAction = null }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        configureAppCheck(this, intent)
        handleIncomingShortcutIntent(intent)
    }

    private fun handleIncomingShortcutIntent(intent: Intent?) {
        val action = intent?.action ?: return
        if (action == ACTION_QUICK_CONNECT || action == ACTION_AUTO_BEST) {
            pendingShortcutAction = action
        }
    }
}

@Composable
fun OrcaMainScreen(
    isPersian: Boolean,
    profileRepository: ProfileRepository,
    subscriptionRepository: SubscriptionRepository,
    proxyServerRepository: ProxyServerRepository,
    aiService: ProxyAiService,
    preferences: OrcaPreferences,
    cloudSyncViewModel: CloudSyncViewModel? = null,
    adminPanelViewModel: AdminPanelViewModel? = null,
    licenseActivationService: LicenseActivationService? = null,
    userDisplayName: String = "",
    userEmail: String = "",
    isAdmin: Boolean = false,
    cloudProfilesState: CloudUiState<List<com.example.data.remote.CloudProfile>> = CloudUiState.Loading,
    cloudSubsCount: Int = 0,
    isCloudSyncing: Boolean = false,
    syncMessage: String? = null,
    onSyncCloudNow: () -> Unit = {},
    onResetLocalToCloudNow: () -> Unit = {},
    onSignOut: () -> Unit = {},
    onToggleLanguage: () -> Unit,
    shortcutAction: String? = null,
    onShortcutHandled: () -> Unit = {}
) {
    var currentTab by remember { mutableStateOf(AppTab.Home) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showQrScannerDialog by remember { mutableStateOf(false) }
    var showManualAddDialog by remember { mutableStateOf(false) }
    var showSpeedTestDialog by remember { mutableStateOf(false) }
    var showIpLeakDialog by remember { mutableStateOf(false) }
    var showCoreTestDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showSplitTunnelDialog by remember { mutableStateOf(false) }
    var showDnsDialog by remember { mutableStateOf(false) }
    var showAntiDpiDialog by remember { mutableStateOf(false) }
    var showMultiHopDialog by remember { mutableStateOf(false) }
    var showCustomRulesDialog by remember { mutableStateOf(false) }
    var showGeoManagementDialog by remember { mutableStateOf(false) }
    var showAdminPanelDialog by remember { mutableStateOf(false) }
    var showLicenseActivationDialog by remember { mutableStateOf(false) }
    var isLicenseActivating by remember { mutableStateOf(false) }
    var licenseActivateError by remember { mutableStateOf<String?>(null) }

    val appSettings by preferences.settingsFlow.collectAsStateWithLifecycle(
        initialValue = OrcaAppSettings()
    )

    val proxyConnectionViewModel: ProxyConnectionViewModel = viewModel(factory = ProxyConnectionViewModel.Factory)
    val proxyUiState by proxyConnectionViewModel.uiState.collectAsStateWithLifecycle()

    val connectionStatus = proxyUiState.connectionStatus
    val upSpeed = proxyUiState.uplinkSpeed
    val downSpeed = proxyUiState.downlinkSpeed

    val profiles by profileRepository.getAllProfiles().collectAsStateWithLifecycle(initialValue = emptyList())
    val proxyServers by proxyServerRepository.allProxyServers.collectAsStateWithLifecycle(initialValue = emptyList())
    val activeProxyServer by proxyServerRepository.activeProxyServer.collectAsStateWithLifecycle(initialValue = null)

    var activeProfileId by remember { mutableStateOf<String?>(null) }
    var aiDiagnosticProxy by remember { mutableStateOf<ProxyServer?>(null) }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Clean up any legacy dummy placeholder servers if previously inserted
    LaunchedEffect(Unit) {
        val dummyIds = profiles.filter { it.serverAddress.contains("orca-proxy.net") }.map { it.id }
        if (dummyIds.isNotEmpty()) {
            profileRepository.deleteProfiles(dummyIds)
        }
        val dummyProxyList = proxyServers.filter { 
            it.host.contains("proxy.corp-secure") || 
            it.host.contains("privacytunnel.io") || 
            it.host.contains("fastnode.org") 
        }
        for (dp in dummyProxyList) {
            proxyServerRepository.deleteProxyServerById(dp.id)
        }
    }

    LaunchedEffect(profiles, appSettings.activeProfileId) {
        proxyConnectionViewModel.updateCandidateProfiles(profiles)
        if (activeProfileId == null || profiles.none { it.id == activeProfileId }) {
            val saved = appSettings.activeProfileId
            activeProfileId = if (saved != null && profiles.any { it.id == saved }) {
                saved
            } else {
                profiles.firstOrNull()?.id
            }
        }
    }

    LaunchedEffect(appSettings.isAutoFailover, appSettings.failoverThresholdMs) {
        proxyConnectionViewModel.setAutoFailoverEnabled(appSettings.isAutoFailover)
        proxyConnectionViewModel.setFailoverThresholdMs(appSettings.failoverThresholdMs)
    }

    LaunchedEffect(Unit) {
        proxyConnectionViewModel.registerFailoverCallback { nextBest ->
            scope.launch(Dispatchers.Main) {
                activeProfileId = nextBest.id
                scope.launch { preferences.setActiveProfileId(nextBest.id) }
                VpnController.startVpn(context, nextBest)
                Toast.makeText(
                    context,
                    if (isPersian) "سوییچ خودکار به سرور سریع‌تر: ${nextBest.name}" else "Auto-Failover switched to ${nextBest.name}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    val activeProfile = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull()
    val relayProfile = profiles.firstOrNull { it.id == appSettings.relayProfileId }

    LaunchedEffect(appSettings, relayProfile) {
        proxyConnectionViewModel.updateConnectionSettings(appSettings, relayProfile)
    }

    // VPN Permission Launcher
    val vpnLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && activeProfile != null) {
            proxyConnectionViewModel.connect(context, activeProfile)
        } else {
            proxyConnectionViewModel.disconnect(context)
            Toast.makeText(
                context,
                if (isPersian) "مجوز دسترسی VPN برای برقراری تونل الزامی است" else "VPN Permission required to tunnel traffic",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    LaunchedEffect(proxyUiState.latencyMs) {
        val lat = proxyUiState.latencyMs
        if (lat != null && lat > 0 && activeProfile != null) {
            val realDelay = lat.toInt()
            val tcpPing = activeProfile.pingMs.takeIf { it > 0 } ?: realDelay
            profileRepository.updateLatency(activeProfile.id, tcpPing, realDelay)
        }
    }

    LaunchedEffect(shortcutAction, profiles) {
        val action = shortcutAction ?: return@LaunchedEffect
        if (profiles.isEmpty()) {
            delay(500)
            if (profiles.isEmpty()) {
                onShortcutHandled()
                Toast.makeText(
                    context,
                    if (isPersian) "ابتدا یک کانفیگ یا اشتراک اضافه کنید" else "Please add or select a server first",
                    Toast.LENGTH_SHORT
                ).show()
                showImportDialog = true
            }
            return@LaunchedEffect
        }
        val targetProfile = if (action == MainActivity.ACTION_AUTO_BEST) {
            profiles.filter { it.realDelayMs > 0 }.minByOrNull { it.realDelayMs }
                ?: profiles.filter { it.pingMs > 0 }.minByOrNull { it.pingMs }
                ?: profiles.firstOrNull()
        } else {
            profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull()
        }
        onShortcutHandled()
        if (targetProfile != null) {
            activeProfileId = targetProfile.id
            preferences.setActiveProfileId(targetProfile.id)
            val vpnIntent = VpnService.prepare(context)
            if (vpnIntent != null) {
                vpnLauncher.launch(vpnIntent)
            } else {
                proxyConnectionViewModel.connect(context, targetProfile)
            }
        }
    }

    fun handleConnectToggle() {
        if (connectionStatus == ConnectionStatus.Connected || connectionStatus == ConnectionStatus.Connecting) {
            proxyConnectionViewModel.disconnect(context)
        } else {
            if (activeProfile == null) {
                Toast.makeText(
                    context,
                    if (isPersian) "ابتدا یک کانفیگ یا اشتراک اضافه کنید" else "Please add or select a server first",
                    Toast.LENGTH_SHORT
                ).show()
                showImportDialog = true
                return
            }
            val vpnIntent = VpnService.prepare(context)
            if (vpnIntent != null) {
                vpnLauncher.launch(vpnIntent)
            } else {
                proxyConnectionViewModel.connect(context, activeProfile)
            }
        }
    }

    fun importTextOrSubscription(rawText: String) {
        val cleaned = rawText
            .replace(Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060\\uFEFF]"), "")
            .trim()
        if (cleaned.isEmpty()) {
            Toast.makeText(
                context,
                if (isPersian) "متن یا لینک وارد نشده است" else "Input text is empty",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        scope.launch {
            // Decode sub:// base64 wrapper if present
            val normalizedInput = if (cleaned.startsWith("sub://", ignoreCase = true)) {
                val b64 = cleaned.substringAfter("://").substringBefore("#").trim()
                runCatching {
                    String(android.util.Base64.decode(b64, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.DEFAULT))
                }.getOrDefault(cleaned)
            } else {
                cleaned
            }

            // Detect direct subscription HTTP/HTTPS URLs when the payload is URL(s)
            val lines = normalizedInput.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val subUrls = lines.filter { line ->
                (line.startsWith("https://", ignoreCase = true) || line.startsWith("http://", ignoreCase = true)) &&
                    !line.contains(" ")
            }.distinct()

            var importedNodesTotal = 0
            var syncedSubCount = 0
            var lastSubError: String? = null

            val nonUrlText = lines.filterNot { it in subUrls }.joinToString("\n").trim()
            if (nonUrlText.isNotEmpty()) {
                val imported = profileRepository.importAndReturnFromText(nonUrlText)
                if (imported.isNotEmpty()) {
                    cloudSyncViewModel?.backupProfiles(imported)
                    importedNodesTotal += imported.size
                    if (activeProfileId == null) {
                        activeProfileId = imported.first().id
                        preferences.setActiveProfileId(imported.first().id)
                    }
                }
            }

            if (subUrls.isNotEmpty()) {
                Toast.makeText(
                    context,
                    if (isPersian) "در حال دریافت سرورها از لینک سابسکریپشن…" else "Fetching servers from subscription URL…",
                    Toast.LENGTH_SHORT
                ).show()
                val existingSubs = subscriptionRepository.getAllSubscriptions().first()
                for (subUrl in subUrls) {
                    val existing = existingSubs.firstOrNull { it.url.trim() == subUrl }
                    val sub = existing ?: Subscription(
                        id = UUID.randomUUID().toString(),
                        name = runCatching { Uri.parse(subUrl).host?.takeIf { it.isNotBlank() } }.getOrNull()
                            ?: "Subscription",
                        url = subUrl,
                        isEnabled = true,
                        isAutoUpdate = true
                    ).also { created ->
                        subscriptionRepository.insertSubscription(created)
                        cloudSyncViewModel?.backupSubscription(created)
                    }
                    val syncRes = withContext(Dispatchers.IO) {
                        subscriptionRepository.syncSubscription(sub.id)
                    }
                    if (syncRes.isSuccess && syncRes.totalParsed > 0) {
                        syncedSubCount++
                        importedNodesTotal += syncRes.totalParsed
                        val syncedProfiles = profileRepository.getAllProfiles().first().filter { it.subscriptionId == sub.id }
                        if (syncedProfiles.isNotEmpty()) {
                            cloudSyncViewModel?.backupProfiles(syncedProfiles)
                            if (activeProfileId == null) {
                                activeProfileId = syncedProfiles.first().id
                                preferences.setActiveProfileId(syncedProfiles.first().id)
                            }
                        }
                    } else if (!syncRes.errorMessage.isNullOrBlank()) {
                        lastSubError = syncRes.errorMessage
                    }
                }
            }

            // Fallback: try whole normalizedInput if neither explicit sub URL nor nonUrlText succeeded
            if (importedNodesTotal == 0 && subUrls.isEmpty()) {
                val fallbackImported = profileRepository.importAndReturnFromText(normalizedInput)
                if (fallbackImported.isNotEmpty()) {
                    cloudSyncViewModel?.backupProfiles(fallbackImported)
                    importedNodesTotal += fallbackImported.size
                    if (activeProfileId == null) {
                        activeProfileId = fallbackImported.first().id
                        preferences.setActiveProfileId(fallbackImported.first().id)
                    }
                }
            }

            val toastMsg = when {
                syncedSubCount > 0 && importedNodesTotal > 0 -> if (isPersian) {
                    "اشتراک ثبت شد و $importedNodesTotal سرور با موفقیت وارد شد"
                } else {
                    "Synced subscription & imported $importedNodesTotal server(s)"
                }
                importedNodesTotal > 0 -> if (isPersian) {
                    "$importedNodesTotal سرور با موفقیت وارد شد"
                } else {
                    "Successfully imported $importedNodesTotal server(s)"
                }
                !lastSubError.isNullOrBlank() -> if (isPersian) {
                    "خطا در دریافت ساب: $lastSubError"
                } else {
                    "Subscription sync failed: $lastSubError"
                }
                else -> if (isPersian) {
                    "کانفیگ یا لینک ساب معتبری شناسایی نشد"
                } else {
                    "No valid proxy configs or subscription URL detected"
                }
            }
            Toast.makeText(context, toastMsg, Toast.LENGTH_LONG).show()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            showQrScannerDialog = true
        } else {
            Toast.makeText(
                context,
                if (isPersian) "برای اسکن QR با دوربین، مجوز دوربین را تایید کنید یا از گالری انتخاب کنید"
                else "Camera permission required to scan QR, or pick an image from Gallery",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val galleryQrLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val decoded = withContext(Dispatchers.IO) {
                    QrCodeUtils.decodeQrFromUri(context, uri)
                }
                if (!decoded.isNullOrBlank()) {
                    importTextOrSubscription(decoded)
                } else {
                    Toast.makeText(
                        context,
                        if (isPersian) "کد QR معتبری در تصویر انتخاب‌شده یافت نشد" else "No readable QR code found in image",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    fun openCameraQrScanner() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            showQrScannerDialog = true
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun openGalleryQrPicker() {
        galleryQrLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    if (showQrScannerDialog) {
        QrScannerDialog(
            isPersian = isPersian,
            onResult = { decoded ->
                showQrScannerDialog = false
                importTextOrSubscription(decoded)
            },
            onPickFromGallery = {
                openGalleryQrPicker()
            },
            onDismiss = { showQrScannerDialog = false }
        )
    }

    if (showImportDialog) {
        ImportConfigDialog(
            isPersian = isPersian,
            onDismiss = { showImportDialog = false },
            onScanQr = {
                showImportDialog = false
                openCameraQrScanner()
            },
            onPickGalleryQr = {
                showImportDialog = false
                openGalleryQrPicker()
            },
            onImport = { rawText ->
                importTextOrSubscription(rawText)
                showImportDialog = false
            }
        )
    }

    if (showManualAddDialog) {
        ServerEditorDialog(
            initialProfile = null,
            onDismiss = { showManualAddDialog = false },
            onSave = { newProfile ->
                scope.launch {
                    profileRepository.insertProfile(newProfile)
                    cloudSyncViewModel?.backupProfile(newProfile)
                    Toast.makeText(context, "Server saved", Toast.LENGTH_SHORT).show()
                }
                showManualAddDialog = false
            }
        )
    }

    if (aiDiagnosticProxy != null) {
        ProxyAiDiagnosticDialog(
            server = aiDiagnosticProxy!!,
            aiService = aiService,
            onDismiss = { aiDiagnosticProxy = null }
        )
    }

    if (showSpeedTestDialog) {
        SpeedTestDialog(
            serverName = activeProfile?.name ?: activeProxyServer?.name ?: "Active Tunnel Node",
            activeProfile = activeProfile,
            isConnected = connectionStatus == ConnectionStatus.Connected,
            onDismiss = { showSpeedTestDialog = false }
        )
    }

    if (showIpLeakDialog) {
        IpLeakInspectorDialog(
            isConnected = connectionStatus == ConnectionStatus.Connected,
            activeServerName = activeProfile?.name ?: activeProxyServer?.name,
            appSettings = appSettings,
            relayProfileName = relayProfile?.name,
            onDismiss = { showIpLeakDialog = false }
        )
    }

    if (showCoreTestDialog) {
        CoreTestDialog(
            isPersian = isPersian,
            activeProfile = activeProfile,
            appSettings = appSettings,
            relayProfile = relayProfile,
            onDismiss = { showCoreTestDialog = false }
        )
    }

    if (showBackupDialog) {
        BackupRestoreDialog(
            profiles = profiles,
            proxyServers = proxyServers,
            profileRepository = profileRepository,
            proxyServerRepository = proxyServerRepository,
            onDismiss = { showBackupDialog = false }
        )
    }

    if (showSplitTunnelDialog) {
        PerAppProxyDialog(
            initialBypassedPackages = appSettings.bypassedPackages,
            onSave = { bypassedPackages ->
                scope.launch {
                    preferences.setBypassedPackages(bypassedPackages)
                    if (connectionStatus == ConnectionStatus.Connected && activeProfile != null) {
                        VpnController.startVpn(context, activeProfile)
                    }
                }
            },
            onDismiss = { showSplitTunnelDialog = false }
        )
    }

    if (showCustomRulesDialog) {
        CustomRulesDialog(
            initialDirectRules = appSettings.customDirectRules,
            initialProxyRules = appSettings.customProxyRules,
            initialBlockRules = appSettings.customBlockRules,
            isPersian = isPersian,
            onSave = { direct, proxy, block ->
                scope.launch {
                    preferences.setCustomRoutingRules(direct, proxy, block)
                    if (connectionStatus == ConnectionStatus.Connected && activeProfile != null) {
                        VpnController.startVpn(context, activeProfile)
                    }
                }
            },
            onDismiss = { showCustomRulesDialog = false }
        )
    }

    if (showGeoManagementDialog) {
        GeoManagementDialog(
            preferences = preferences,
            initialSource = appSettings.geoAssetSource,
            initialCustomIpUrl = appSettings.geoIpCustomUrl,
            initialCustomSiteUrl = appSettings.geoSiteCustomUrl,
            isPersian = isPersian,
            onGeoUpdated = {
                if (connectionStatus == ConnectionStatus.Connected && activeProfile != null) {
                    VpnController.startVpn(context, activeProfile)
                }
            },
            onDismiss = { showGeoManagementDialog = false }
        )
    }

    if (showDnsDialog) {
        DnsSettingsDialog(
            selectedDns = appSettings.dnsProviderName,
            isPersian = isPersian,
            onSelectDns = { dnsOption ->
                scope.launch {
                    preferences.setDnsSettings(dnsOption.name, dnsOption.primary, dnsOption.dohUrl)
                    if (connectionStatus == ConnectionStatus.Connected && activeProfile != null) {
                        VpnController.startVpn(context, activeProfile)
                    }
                    Toast.makeText(
                        context,
                        if (isPersian) "تنظیمات DNS روی ${dnsOption.name} ذخیره شد" else "DNS saved: ${dnsOption.name}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onDismiss = { showDnsDialog = false }
        )
    }

    if (showAntiDpiDialog) {
        AntiDpiSettingsDialog(
            appSettings = appSettings,
            isPersian = isPersian,
            onSave = { fragEnabled, packets, length, interval, utls, muxEnabled, muxConcurrency, gamingModeEnabled ->
                scope.launch {
                    preferences.setFragmentSettings(fragEnabled, packets, length, interval)
                    preferences.setUtlsFingerprint(utls)
                    preferences.setMuxSettings(muxEnabled, muxConcurrency)
                    preferences.setGamingModeEnabled(gamingModeEnabled)
                    if (connectionStatus == ConnectionStatus.Connected && activeProfile != null) {
                        VpnController.startVpn(context, activeProfile)
                    }
                    Toast.makeText(
                        context,
                        if (isPersian) "تنظیمات ضد فیلتر، Mux و حالت گیمینگ اعمال شد" else "Speed Optimizer, Gaming & Anti-DPI applied",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onDismiss = { showAntiDpiDialog = false }
        )
    }

    if (showMultiHopDialog) {
        MultiHopDialog(
            isMultiHopEnabled = appSettings.isMultiHopEnabled,
            selectedRelayId = appSettings.relayProfileId,
            activeExitProfile = activeProfile,
            allProfiles = profiles,
            isPersian = isPersian,
            onSave = { multiHopEnabled, relayId ->
                scope.launch {
                    preferences.setMultiHopSettings(multiHopEnabled, relayId)
                    if (connectionStatus == ConnectionStatus.Connected && activeProfile != null) {
                        VpnController.startVpn(context, activeProfile)
                    }
                    Toast.makeText(
                        context,
                        if (isPersian) "تنظیمات زنجیره چندلایه ذخیره شد" else "Multi-Hop chain updated",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onDismiss = { showMultiHopDialog = false }
        )
    }

    if (showLicenseActivationDialog && licenseActivationService != null) {
        LicenseActivationDialog(
            isPersian = isPersian,
            isLoading = isLicenseActivating,
            errorMessage = licenseActivateError,
            onDismiss = { if (!isLicenseActivating) showLicenseActivationDialog = false },
            onActivate = { rawKey ->
                scope.launch {
                    isLicenseActivating = true
                    licenseActivateError = null
                    licenseActivationService.activateLicenseKey(rawKey, isPersian)
                        .onSuccess { res ->
                            isLicenseActivating = false
                            showLicenseActivationDialog = false
                            Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                        }
                        .onFailure { err ->
                            isLicenseActivating = false
                            licenseActivateError = err.localizedMessage
                                ?: if (isPersian) "فعال‌سازی لایسنس ناموفق بود" else "License activation failed"
                        }
                }
            }
        )
    }

    if (showAdminPanelDialog && isAdmin && cloudSyncViewModel != null && adminPanelViewModel != null) {
        val adminUsersState by cloudSyncViewModel.adminUsers.collectAsStateWithLifecycle()
        val adminGrantsState by cloudSyncViewModel.adminEmailGrants.collectAsStateWithLifecycle()
        val adminEmailsState by cloudSyncViewModel.adminEmails.collectAsStateWithLifecycle()
        val selectedTargetUid by cloudSyncViewModel.selectedAdminTargetUid.collectAsStateWithLifecycle()
        val selectedUserProfiles by cloudSyncViewModel.adminSelectedUserProfiles.collectAsStateWithLifecycle()
        val selectedUserSubs by cloudSyncViewModel.adminSelectedUserSubscriptions.collectAsStateWithLifecycle()
        val isAdminBusy by cloudSyncViewModel.isAdminBusy.collectAsStateWithLifecycle()
        val adminStatusMessage by cloudSyncViewModel.adminStatusMessage.collectAsStateWithLifecycle()
        val adminStatusIsError by cloudSyncViewModel.adminStatusIsError.collectAsStateWithLifecycle()

        AdminPanelDialog(
            isPersian = isPersian,
            appSettings = appSettings,
            adminPanelViewModel = adminPanelViewModel,
            usersState = adminUsersState,
            grantsState = adminGrantsState,
            adminEmailsState = adminEmailsState,
            selectedTargetUid = selectedTargetUid,
            selectedUserProfiles = selectedUserProfiles,
            selectedUserSubscriptions = selectedUserSubs,
            isCloudBusy = isAdminBusy,
            cloudStatusMessage = adminStatusMessage,
            cloudStatusIsError = adminStatusIsError,
            onSelectTargetUser = { cloudSyncViewModel.selectAdminTargetUser(it) },
            onAssignToEmail = { email, isSub, title, rawInput ->
                cloudSyncViewModel.assignToUserByEmail(
                    targetEmail = email,
                    isSubscription = isSub,
                    title = title,
                    rawInput = rawInput,
                    isPersian = isPersian
                )
            },
            onDeleteUserProfile = { targetUid, profileId ->
                cloudSyncViewModel.deleteAdminUserProfile(targetUid, profileId, isPersian)
            },
            onDeleteUserSubscription = { targetUid, subId ->
                cloudSyncViewModel.deleteAdminUserSubscription(targetUid, subId, isPersian)
            },
            onClearAllUserConfigs = { targetUid, email ->
                cloudSyncViewModel.clearAllAdminUserConfigs(targetUid, email, isPersian)
            },
            onDeleteEmailGrant = { grantId ->
                val targetEmail = (adminGrantsState as? CloudUiState.Success)?.data
                    ?.firstOrNull { it.id == grantId }?.targetEmail
                cloudSyncViewModel.deleteAdminEmailGrant(grantId, targetEmail, isPersian)
            },
            onAddAdminEmail = { email ->
                cloudSyncViewModel.addAdminEmail(email, isPersian)
            },
            onRemoveAdminEmail = { email ->
                cloudSyncViewModel.removeAdminEmail(email, isPersian)
            },
            onClearCloudStatus = { cloudSyncViewModel.clearAdminStatus() },
            onDismiss = { showAdminPanelDialog = false }
        )
    }

    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            OrcaBottomBar(
                currentTab = currentTab,
                onTabSelected = { currentTab = it }
            )
        }
    ) { innerPadding ->
        AuroraBackground(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding()),
            enableAnimation = appSettings.isGlassEffects,
            connectionStatus = connectionStatus
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                OrcaTopBar(
                    isPersian = isPersian,
                    connectionStatus = connectionStatus,
                    onToggleLanguage = onToggleLanguage
                )

                when (currentTab) {
                    AppTab.Home -> HomeScreen(
                        activeProfile = activeProfile,
                        activeProxyServer = activeProxyServer,
                        connectionStatus = connectionStatus,
                        upSpeed = upSpeed,
                        downSpeed = downSpeed,
                        downSpeedHistoryBps = proxyUiState.downSpeedHistoryBps,
                        upSpeedHistoryBps = proxyUiState.upSpeedHistoryBps,
                        totalUpload = proxyUiState.totalUpload,
                        totalDownload = proxyUiState.totalDownload,
                        formattedDuration = proxyUiState.formattedDuration,
                        latencyDisplay = proxyUiState.formattedLatency,
                        isTestingLatency = proxyUiState.isTestingLatency,
                        errorMessage = proxyUiState.errorMessage,
                        latencyError = proxyUiState.latencyError,
                        diagnosticHint = proxyUiState.diagnosticHint,
                        standbyCount = profiles.count { it.id != activeProfile?.id },
                        appSettings = appSettings,
                        relayProfileName = relayProfile?.name,
                        connectionHealthScore = proxyUiState.connectionHealthScore,
                        failoverCount = proxyUiState.failoverCount,
                        isFailoverInProgress = proxyUiState.isFailoverInProgress,
                        onToggleConnection = { handleConnectToggle() },
                        onDismissError = { proxyConnectionViewModel.clearError() },
                        onOpenLogs = { currentTab = AppTab.Tools },
                        onSwitchProbeToCloudflare = {
                            scope.launch {
                                preferences.setTestUrl(PingManager.CLOUDFLARE_HTTP_TEST_URL)
                                val updatedSettings = appSettings.copy(testUrl = PingManager.CLOUDFLARE_HTTP_TEST_URL)
                                proxyConnectionViewModel.updateConnectionSettings(updatedSettings, relayProfile)
                                if (activeProfile != null && connectionStatus == ConnectionStatus.Connected) {
                                    proxyConnectionViewModel.measureLatency(activeProfile)
                                }
                                Toast.makeText(
                                    context,
                                    if (isPersian) "تست پینگ روی Cloudflare 204 تنظیم شد" else "Probe endpoint switched to Cloudflare 204",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onDisableFragmentAndReconnect = {
                            scope.launch {
                                preferences.setFragmentSettings(
                                    enabled = false,
                                    packets = appSettings.fragmentPackets,
                                    length = appSettings.fragmentLength,
                                    interval = appSettings.fragmentInterval
                                )
                                if (activeProfile != null) {
                                    VpnController.startVpn(context, activeProfile)
                                }
                                Toast.makeText(
                                    context,
                                    if (isPersian) "Fragment غیرفعال و اتصال مجدد انجام شد" else "Fragment disabled & reconnecting",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onSwitchToBestNode = {
                            proxyConnectionViewModel.forceFailoverNow()
                        },
                        onQuickTest = {
                            if (activeProfile != null) {
                                scope.launch {
                                    Toast.makeText(
                                        context,
                                        if (isPersian) "در حال تست پینگ سرور ${activeProfile.name}…" else "Testing ${activeProfile.name}…",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    if (connectionStatus == ConnectionStatus.Connected) {
                                        proxyConnectionViewModel.measureLatency(activeProfile)
                                    } else {
                                        val (ping, realDelay) = PingManager.testProfile(
                                            profile = activeProfile,
                                            timeoutMs = 3500,
                                            settings = appSettings
                                        )
                                        profileRepository.updateLatency(activeProfile.id, ping, realDelay)
                                        val msg = when {
                                            realDelay > 0 -> "TCP: ${ping}ms • Xray: ${realDelay}ms"
                                            ping > 0 -> "TCP: ${ping}ms • Proxy handshake failed"
                                            else -> if (isPersian) "سرور پاسخ نداد (Timeout)" else "Node unreachable"
                                        }
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            } else {
                                Toast.makeText(
                                    context,
                                    if (isPersian) "ابتدا یک سرور انتخاب کنید" else "Please select a server first",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onAutoSelectBest = {
                            if (!appSettings.isAutoSelectBestEnabled) {
                                Toast.makeText(
                                    context,
                                    if (isPersian) "انتخاب خودکار بهترین سرور غیرفعال است" else "Auto-Select Best Server is disabled",
                                    Toast.LENGTH_SHORT
                                ).show()
                                return@HomeScreen
                            }
                            val best = profiles.filter { it.realDelayMs > 0 }.minByOrNull { it.realDelayMs }
                                ?: profiles.filter { it.pingMs > 0 }.minByOrNull { it.pingMs }
                                ?: profiles.firstOrNull()
                            if (best != null) {
                                val shownDelay = if (best.realDelayMs > 0) best.realDelayMs else best.pingMs
                                activeProfileId = best.id
                                scope.launch { preferences.setActiveProfileId(best.id) }
                                Toast.makeText(context, "Smart Route: ${best.name} (${shownDelay}ms)", Toast.LENGTH_SHORT).show()
                                if (connectionStatus == ConnectionStatus.Connected) {
                                    VpnController.startVpn(context, best)
                                }
                            }
                        },
                        onOpenSpeedTest = { showSpeedTestDialog = true },
                        onOpenIpLeak = { showIpLeakDialog = true },
                        onOpenAntiDpi = { showAntiDpiDialog = true },
                        onOpenMultiHop = { showMultiHopDialog = true },
                        onOpenAiAudit = { server -> aiDiagnosticProxy = server },
                        onGoToProxies = { currentTab = AppTab.Servers },
                        onOpenImport = { showImportDialog = true },
                        onScanQr = { openCameraQrScanner() },
                        onPickGalleryQr = { openGalleryQrPicker() },
                        onQuickPasteClipboard = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clipText = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                            if (clipText.isNotBlank()) {
                                importTextOrSubscription(clipText)
                            } else {
                                Toast.makeText(
                                    context,
                                    if (isPersian) "کلیپ‌بورد خالی است" else "Clipboard is empty",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        isPersian = isPersian
                    )
                    AppTab.Servers -> ServersScreen(
                        profiles = profiles,
                        activeProfileId = activeProfileId,
                        onSelectActiveProfile = { profile ->
                            activeProfileId = profile.id
                            scope.launch { preferences.setActiveProfileId(profile.id) }
                            Toast.makeText(context, "Selected ${profile.name}", Toast.LENGTH_SHORT).show()
                            if (connectionStatus == ConnectionStatus.Connected) {
                                VpnController.startVpn(context, profile)
                            }
                        },
                        onAddClick = { showImportDialog = true },
                        onManualAddClick = { showManualAddDialog = true },
                        onImportClipboard = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clipText = clipboard.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
                            if (clipText.isNotBlank()) {
                                importTextOrSubscription(clipText)
                            } else {
                                Toast.makeText(
                                    context,
                                    if (isPersian) "کلیپ‌بورد خالی است" else "Clipboard is empty",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onToggleFavorite = { profile ->
                            scope.launch {
                                val updated = profile.copy(isFavorite = !profile.isFavorite)
                                profileRepository.toggleFavorite(profile.id, updated.isFavorite)
                                cloudSyncViewModel?.backupProfile(updated)
                            }
                        },
                        onDeleteProfile = { profile ->
                            scope.launch {
                                profileRepository.deleteProfile(profile.id)
                                cloudSyncViewModel?.removeCloudProfile(profile.id)
                            }
                        },
                        onDeleteMultiple = { ids ->
                            scope.launch {
                                profileRepository.deleteProfiles(ids)
                                cloudSyncViewModel?.removeCloudProfiles(ids)
                            }
                        },
                        onSaveProfile = { updated ->
                            scope.launch {
                                profileRepository.updateProfile(updated)
                                cloudSyncViewModel?.backupProfile(updated)
                                Toast.makeText(context, "Server updated", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onTestAll = {
                            scope.launch {
                                val total = profiles.size
                                if (total == 0) {
                                    Toast.makeText(
                                        context,
                                        if (isPersian) "هیچ سروری برای تست وجود ندارد" else "No servers to test",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@launch
                                }
                                Toast.makeText(
                                    context,
                                    if (isPersian) "در حال تست پینگ واقعی تمام $total سرور…" else "Testing real TCP ping for $total nodes…",
                                    Toast.LENGTH_SHORT
                                ).show()

                                val reachableCount = java.util.concurrent.atomic.AtomicInteger(0)
                                PingManager.testAllProfilesConcurrently(
                                    profiles = profiles,
                                    maxConcurrency = appSettings.testConcurrency.coerceIn(4, 12),
                                    timeoutMs = 3500,
                                    settings = appSettings
                                ) { profileId, pingMs, realDelayMs ->
                                    profileRepository.updateLatency(profileId, pingMs, realDelayMs)
                                    if (pingMs > 0) reachableCount.incrementAndGet()
                                }

                                Toast.makeText(
                                    context,
                                    if (isPersian) "تست به پایان رسید: ${reachableCount.get()} از $total سرور فعال هستند" else "Test complete: ${reachableCount.get()} of $total reachable",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onTestProfile = { profile ->
                            scope.launch {
                                Toast.makeText(
                                    context,
                                    if (isPersian) "تست پینگ ${profile.name}…" else "Pinging ${profile.name}…",
                                    Toast.LENGTH_SHORT
                                ).show()
                                val (ping, realDelay) = PingManager.testProfile(
                                    profile = profile,
                                    timeoutMs = 3500,
                                    settings = appSettings
                                )
                                profileRepository.updateLatency(profile.id, ping, realDelay)
                                val msg = when {
                                    realDelay > 0 -> "TCP: ${ping}ms • Xray: ${realDelay}ms"
                                    ping > 0 -> "TCP: ${ping}ms • Proxy handshake failed"
                                    else -> if (isPersian) "خطا: عدم پاسخ سرور (Timeout)" else "Connection timed out"
                                }
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        subscriptionRepository = subscriptionRepository,
                        proxyServerRepository = proxyServerRepository,
                        proxyAiService = aiService,
                        proxyServers = proxyServers,
                        onActiveProxyChanged = { proxy ->
                            Toast.makeText(context, "Activated proxy: ${proxy.name}", Toast.LENGTH_SHORT).show()
                        },
                        onSubscriptionSaved = { sub ->
                            cloudSyncViewModel?.backupSubscription(sub)
                        },
                        onSubscriptionDeleted = { subId ->
                            cloudSyncViewModel?.removeCloudSubscription(subId)
                        },
                        preferences = preferences,
                        isPersian = isPersian
                    )
                    AppTab.Routing -> RoutingScreen(
                        selectedMode = when (appSettings.routingPreference) {
                            com.example.data.preferences.RoutingPreference.GLOBAL -> 0
                            com.example.data.preferences.RoutingPreference.BYPASS_LAN -> 1
                            com.example.data.preferences.RoutingPreference.BYPASS_IRAN -> 2
                            com.example.data.preferences.RoutingPreference.CUSTOM -> 3
                        },
                        onSelectMode = { mode ->
                            val pref = when (mode) {
                                0 -> com.example.data.preferences.RoutingPreference.GLOBAL
                                1 -> com.example.data.preferences.RoutingPreference.BYPASS_LAN
                                2 -> com.example.data.preferences.RoutingPreference.BYPASS_IRAN
                                else -> com.example.data.preferences.RoutingPreference.CUSTOM
                            }
                            scope.launch {
                                preferences.setRoutingPreference(pref)
                                if (connectionStatus == ConnectionStatus.Connected && activeProfile != null) {
                                    VpnController.startVpn(context, activeProfile)
                                }
                            }
                        },
                        onOpenSplitTunnel = { showSplitTunnelDialog = true },
                        onOpenCustomRules = { showCustomRulesDialog = true },
                        onOpenDns = { showDnsDialog = true },
                        onOpenAntiDpi = { showAntiDpiDialog = true },
                        onOpenMultiHop = { showMultiHopDialog = true },
                        onOpenGeoManagement = { showGeoManagementDialog = true },
                        onToggleBlockQuic = { enabled ->
                            scope.launch {
                                preferences.setBlockQuic(enabled)
                                if (connectionStatus == ConnectionStatus.Connected && activeProfile != null) {
                                    VpnController.startVpn(context, activeProfile)
                                }
                            }
                        },
                        onToggleAdBlock = { enabled ->
                            scope.launch {
                                preferences.setAdBlockEnabled(enabled)
                                if (connectionStatus == ConnectionStatus.Connected && activeProfile != null) {
                                    VpnController.startVpn(context, activeProfile)
                                }
                            }
                        },
                        onSelectTestUrl = { url ->
                            scope.launch {
                                preferences.setTestUrl(url)
                                proxyConnectionViewModel.updateConnectionSettings(appSettings.copy(testUrl = url), relayProfile)
                                Toast.makeText(
                                    context,
                                    if (isPersian) "آدرس تست پینگ ذخیره شد" else "Probe endpoint updated",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        selectedDns = appSettings.dnsProviderName,
                        appSettings = appSettings,
                        relayProfileName = relayProfile?.name,
                        isPersian = isPersian
                    )
                    AppTab.Tools -> ToolsScreen(
                        isPersian = isPersian,
                        onOpenCoreTest = { showCoreTestDialog = true },
                        onOpenSpeedTest = { showSpeedTestDialog = true },
                        onOpenIpLeak = { showIpLeakDialog = true },
                        onOpenBackup = { showBackupDialog = true },
                        onOpenDns = { showDnsDialog = true }
                    )
                    AppTab.Settings -> SettingsScreen(
                        isPersian = isPersian,
                        appSettings = appSettings,
                        relayProfileName = relayProfile?.name,
                        isSignedIn = cloudSyncViewModel != null,
                        userDisplayName = userDisplayName,
                        userEmail = userEmail,
                        isAdmin = isAdmin,
                        onOpenAdminPanel = { showAdminPanelDialog = true },
                        onOpenLicenseActivation = {
                            licenseActivateError = null
                            showLicenseActivationDialog = true
                        },
                        onClearLicense = {
                            scope.launch { preferences.clearActiveLicenseSession() }
                        },
                        cloudProfilesState = cloudProfilesState,
                        cloudSubsCount = cloudSubsCount,
                        isCloudSyncing = isCloudSyncing,
                        syncMessage = syncMessage,
                        onSyncCloudNow = onSyncCloudNow,
                        onResetLocalToCloudNow = onResetLocalToCloudNow,
                        onSignOut = onSignOut,
                        onToggleLanguage = onToggleLanguage,
                        onToggleKillSwitch = { enabled -> scope.launch { preferences.setKillSwitch(enabled) } },
                        onToggleAutoReconnect = { enabled -> scope.launch { preferences.setAutoReconnect(enabled) } },
                        onToggleAutoFailover = { enabled -> scope.launch { preferences.setAutoFailover(enabled) } },
                        onToggleAutoSelectBest = { enabled -> scope.launch { preferences.setAutoSelectBestEnabled(enabled) } },
                        onToggleGlassEffects = { enabled -> scope.launch { preferences.setGlassEffects(enabled) } },
                        onToggleCoreBackend = {
                            val next = if (appSettings.coreBackend == com.example.data.preferences.CoreBackend.XRAY)
                                com.example.data.preferences.CoreBackend.SING_BOX
                            else
                                com.example.data.preferences.CoreBackend.XRAY
                            scope.launch { preferences.setCoreBackend(next) }
                        },
                        onOpenAntiDpi = { showAntiDpiDialog = true },
                        onOpenMultiHop = { showMultiHopDialog = true },
                        onResetDatabase = {
                            scope.launch {
                                Toast.makeText(context, "Database up to date", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun ImportConfigDialog(
    isPersian: Boolean = false,
    onDismiss: () -> Unit,
    onScanQr: () -> Unit = {},
    onPickGalleryQr: () -> Unit = {},
    onImport: (String) -> Unit
) {
    var rawText by remember { mutableStateOf("") }
    val context = LocalContext.current

    Dialog(onDismissRequest = onDismiss) {
        DialogSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .testTag("import_config_dialog"),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (isPersian) "افزودن سرور یا اشتراک" else "Import Server or Sub",
                    style = MaterialTheme.typography.headlineSmall,
                    color = OrcaTokens.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (isPersian) {
                        "لینک تکی یا چندتایی (vless, vmess, trojan, ss, JSON)، لینک سابسکریپشن (https://) یا اسکن QR"
                    } else {
                        "Paste server URI(s), subscription URL (https://...), Base64, or Xray JSON"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = OrcaTokens.TextSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onScanQr,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("import_dialog_scan_qr_btn"),
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, OrcaTokens.CyanNeon.copy(alpha = 0.6f))
                    ) {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = null, tint = OrcaTokens.CyanNeon, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isPersian) "دوربین QR" else "Scan QR",
                            color = OrcaTokens.CyanNeon,
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = onPickGalleryQr,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("import_dialog_gallery_qr_btn"),
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, OrcaTokens.MintNeon.copy(alpha = 0.6f))
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = OrcaTokens.MintNeon, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isPersian) "QR گالری" else "Gallery QR",
                            color = OrcaTokens.MintNeon,
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    placeholder = {
                        Text(
                            "vless://... | vmess://... | https://sub.domain.com/...",
                            color = OrcaTokens.TextTertiary
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(130.dp)
                        .testTag("import_config_text_field"),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = OrcaTokens.VioletElectric,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                        focusedTextColor = OrcaTokens.TextPrimary,
                        unfocusedTextColor = OrcaTokens.TextPrimary
                    )
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clipText = clipboard.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
                            rawText = clipText
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(
                            text = if (isPersian) "چسباندن" else "Paste",
                            color = OrcaTokens.CyanNeon
                        )
                    }

                    Row {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(if (isPersian) "لغو" else "Cancel", color = OrcaTokens.TextSecondary)
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Button(
                            onClick = { onImport(rawText) },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("import_config_submit_btn"),
                            colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(if (isPersian) "وارد کردن" else "Import", color = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OrcaTopBar(
    isPersian: Boolean,
    connectionStatus: ConnectionStatus = ConnectionStatus.Disconnected,
    onToggleLanguage: () -> Unit
) {
    val statusDotColor by animateColorAsState(
        targetValue = when (connectionStatus) {
            ConnectionStatus.Connected -> OrcaTokens.MintNeon
            ConnectionStatus.Connecting, ConnectionStatus.Reconnecting -> OrcaTokens.CyanNeon
            ConnectionStatus.Error -> OrcaTokens.RoseNeon
            ConnectionStatus.Disconnected -> OrcaTokens.TextTertiary
        },
        animationSpec = tween(350),
        label = "topbar_status_dot"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .border(
                        width = 1.4.dp,
                        brush = Brush.linearGradient(
                            listOf(OrcaTokens.CyanNeon.copy(alpha = 0.7f), OrcaTokens.VioletNeon.copy(alpha = 0.7f))
                        ),
                        shape = CircleShape
                    )
                    .padding(2.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.orcanet_logo),
                    contentDescription = stringResource(R.string.app_name),
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = OrcaTokens.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(OrcaTokens.GlassFillElevated)
                            .border(0.6.dp, statusDotColor.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Xray v26",
                            style = MaterialTheme.typography.labelSmall,
                            color = OrcaTokens.CyanNeon,
                            fontSize = 10.sp
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.app_tagline),
                    style = MaterialTheme.typography.bodySmall,
                    color = OrcaTokens.TextSecondary
                )
            }
        }

        GlassSurface(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .clickable { onToggleLanguage() }
                .testTag("lang_toggle"),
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
}

@Composable
fun HomeScreen(
    activeProfile: Profile?,
    activeProxyServer: ProxyServer?,
    connectionStatus: ConnectionStatus,
    upSpeed: String,
    downSpeed: String,
    downSpeedHistoryBps: List<Float> = emptyList(),
    upSpeedHistoryBps: List<Float> = emptyList(),
    totalUpload: String = "0 B",
    totalDownload: String = "0 B",
    formattedDuration: String = "00:00",
    latencyDisplay: String = "--",
    isTestingLatency: Boolean = false,
    errorMessage: String? = null,
    latencyError: String? = null,
    diagnosticHint: String? = null,
    standbyCount: Int = 0,
    appSettings: OrcaAppSettings = OrcaAppSettings(),
    relayProfileName: String? = null,
    connectionHealthScore: Int = 100,
    failoverCount: Int = 0,
    isFailoverInProgress: Boolean = false,
    onToggleConnection: () -> Unit,
    onDismissError: () -> Unit = {},
    onOpenLogs: () -> Unit = {},
    onSwitchProbeToCloudflare: () -> Unit = {},
    onDisableFragmentAndReconnect: () -> Unit = {},
    onSwitchToBestNode: () -> Unit = {},
    onQuickTest: () -> Unit,
    onAutoSelectBest: () -> Unit,
    onOpenSpeedTest: () -> Unit,
    onOpenIpLeak: () -> Unit,
    onOpenAntiDpi: () -> Unit = {},
    onOpenMultiHop: () -> Unit = {},
    onOpenAiAudit: (ProxyServer) -> Unit,
    onGoToProxies: () -> Unit,
    onOpenImport: () -> Unit = {},
    onScanQr: () -> Unit = {},
    onPickGalleryQr: () -> Unit = {},
    onQuickPasteClipboard: () -> Unit = {},
    isPersian: Boolean = false
) {
    val flagAndCode = activeProfile?.let { CountryDetector.detectFlagAndCode(it.name, it.serverAddress) }
    val defaultStatusErrorText = stringResource(R.string.status_error)
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Connect Orb
        item {
            Spacer(modifier = Modifier.height(10.dp))
            ConnectOrb(
                status = connectionStatus,
                onClick = onToggleConnection,
                sessionDuration = if (connectionStatus == ConnectionStatus.Connected) formattedDuration else null
            )
            Spacer(modifier = Modifier.height(22.dp))
        }

        // Actionable Connection Doctor Banner
        val activeDiagnosticText = when {
            !errorMessage.isNullOrBlank() -> errorMessage
            connectionStatus == ConnectionStatus.Connected && !latencyError.isNullOrBlank() -> latencyError
            connectionStatus == ConnectionStatus.Error -> defaultStatusErrorText
            else -> null
        }
        val isFatalError = connectionStatus == ConnectionStatus.Error || !errorMessage.isNullOrBlank()
        if (activeDiagnosticText != null) {
            item {
                val accent = if (isFatalError) OrcaTokens.RoseNeon else OrcaTokens.AmberNeon
                val isEofIssue = activeDiagnosticText.contains("eof", ignoreCase = true) ||
                    activeDiagnosticText.contains("closed pipe", ignoreCase = true) ||
                    activeDiagnosticText.contains("connection reset", ignoreCase = true)
                val showCloudflareAction = isEofIssue &&
                    !appSettings.testUrl.contains("cloudflare", ignoreCase = true)
                val showDisableFragmentAction = appSettings.isFragmentEnabled &&
                    (isEofIssue || activeDiagnosticText.contains("handshake", ignoreCase = true) || activeDiagnosticText.contains("tls", ignoreCase = true))
                val showSwitchBestAction = standbyCount > 0

                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("connection_error_banner"),
                    shape = RoundedCornerShape(22.dp),
                    tint = accent.copy(alpha = 0.14f),
                    borderBrush = if (isFatalError) OrcaTokens.ErrorStrokeGradient else Brush.horizontalGradient(
                        listOf(accent.copy(alpha = 0.75f), accent.copy(alpha = 0.25f))
                    ),
                    borderWidth = 1.dp
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isFatalError) Icons.Filled.ErrorOutline else Icons.Filled.WarningAmber,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(
                                        if (isFatalError) R.string.error_banner_title
                                        else R.string.warning_handshake_title
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = accent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            IconButton(
                                onClick = onDismissError,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("connection_error_dismiss_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.action_dismiss),
                                    tint = OrcaTokens.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = activeDiagnosticText,
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.TextPrimary,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (!diagnosticHint.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = diagnosticHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = OrcaTokens.CyanNeon,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.testTag("connection_doctor_hint")
                            )
                        }

                        if (showCloudflareAction || showDisableFragmentAction || showSwitchBestAction) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (showCloudflareAction) {
                                    DoctorActionChip(
                                        label = if (isPersian) "تست با Cloudflare 204" else "Use Cloudflare 204",
                                        accent = OrcaTokens.CyanNeon,
                                        testTag = "doctor_chip_cloudflare_probe",
                                        onClick = onSwitchProbeToCloudflare
                                    )
                                }
                                if (showDisableFragmentAction) {
                                    DoctorActionChip(
                                        label = if (isPersian) "خاموش کردن Fragment" else "Disable Fragment",
                                        accent = OrcaTokens.AmberNeon,
                                        testTag = "doctor_chip_disable_fragment",
                                        onClick = onDisableFragmentAndReconnect
                                    )
                                }
                                if (showSwitchBestAction) {
                                    DoctorActionChip(
                                        label = if (isPersian) "تغییر به بهترین سرور" else "Switch Best Node",
                                        accent = OrcaTokens.MintNeon,
                                        testTag = "doctor_chip_switch_best",
                                        onClick = onSwitchToBestNode
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = onOpenLogs,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.action_view_logs),
                                    color = OrcaTokens.CyanNeon,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            if (isFatalError && activeProfile != null) {
                                TextButton(
                                    onClick = onToggleConnection,
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.action_retry),
                                        color = accent,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }

        // Live Throughput & Session Telemetry Card
        item {
            val isConnected = connectionStatus == ConnectionStatus.Connected
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                tint = OrcaTokens.GlassFill,
                borderBrush = if (isConnected) OrcaTokens.ConnectedStrokeGradient else OrcaTokens.GlassStrokeGradient,
                borderWidth = 1.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 15.dp),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SpeedMetric(
                            icon = Icons.Filled.ArrowDownward,
                            label = stringResource(R.string.speed_down),
                            value = if (isConnected) downSpeed else "0 KB/s",
                            accentColor = OrcaTokens.CyanNeon
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(36.dp)
                                .background(Color.White.copy(alpha = 0.10f))
                        )
                        SpeedMetric(
                            icon = Icons.Filled.ArrowUpward,
                            label = stringResource(R.string.speed_up),
                            value = if (isConnected) upSpeed else "0 KB/s",
                            accentColor = OrcaTokens.VioletElectric
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(36.dp)
                                .background(Color.White.copy(alpha = 0.10f))
                        )
                        SpeedMetric(
                            icon = Icons.Filled.Bolt,
                            label = stringResource(R.string.real_delay),
                            value = if (isConnected) latencyDisplay else "--",
                            accentColor = OrcaTokens.MintNeon
                        )
                    }

                    // Live Throughput 30s Dual-Line Sparkline
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.06f))
                    )
                    LiveThroughputSparkline(
                        downHistoryBps = downSpeedHistoryBps,
                        upHistoryBps = upSpeedHistoryBps,
                        isActive = isConnected,
                        isPersian = isPersian,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )

                    // Bottom Session Totals + Persistent Daily/Monthly Bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.08f))
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(OrcaTokens.BgVoid.copy(alpha = 0.35f))
                            .padding(horizontal = 18.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDownward,
                                    contentDescription = null,
                                    tint = OrcaTokens.CyanNeon.copy(alpha = 0.8f),
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isConnected) totalDownload else "0 B",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = OrcaTokens.TextSecondary
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.ArrowUpward,
                                    contentDescription = null,
                                    tint = OrcaTokens.VioletElectric.copy(alpha = 0.8f),
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isConnected) totalUpload else "0 B",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = OrcaTokens.TextSecondary
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Timer,
                                    contentDescription = null,
                                    tint = OrcaTokens.MintNeon.copy(alpha = 0.8f),
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isConnected) formattedDuration else "00:00",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = if (isConnected) OrcaTokens.MintNeon else OrcaTokens.TextTertiary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val todayText = XrayTrafficStats.formatBytes(appSettings.todayTotalBytes)
                            val monthText = XrayTrafficStats.formatBytes(appSettings.monthTotalBytes)
                            Text(
                                text = if (isPersian) "مصرف امروز: $todayText" else "Today: $todayText",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = OrcaTokens.TextTertiary,
                                fontSize = 10.sp
                            )
                            Text(
                                text = if (isPersian) "ماهانه: $monthText" else "Month: $monthText",
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = OrcaTokens.TextTertiary,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        if (appSettings.activeLicense.isActive) {
            item {
                val lic = appSettings.activeLicense
                val remainingDays = if (lic.expireAtMs > 0L) {
                    ((lic.expireAtMs - System.currentTimeMillis()).coerceAtLeast(0L) / 86400_000L).toInt()
                } else null
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_active_license_card"),
                    shape = RoundedCornerShape(22.dp),
                    tint = OrcaTokens.GlassFillElevated,
                    borderBrush = Brush.horizontalGradient(
                        listOf(OrcaTokens.MintNeon.copy(alpha = 0.7f), OrcaTokens.CyanNeon.copy(alpha = 0.4f))
                    ),
                    borderWidth = 1.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(OrcaTokens.MintNeon.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Key,
                                    contentDescription = null,
                                    tint = OrcaTokens.MintNeon,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = lic.title.ifBlank { if (isPersian) "اشتراک لایسنس فعال" else "Active License Plan" },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = OrcaTokens.TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(LicenseManager.formatBytes(lic.trafficLimitBytes))
                                        append(" • ")
                                        if (remainingDays != null) {
                                            append(if (isPersian) "$remainingDays روز باقیمانده" else "$remainingDays d left")
                                        } else {
                                            append(if (isPersian) "زمان نامحدود" else "Unlimited time")
                                        }
                                        append(" • ")
                                        append(
                                            if (lic.maxDevices <= 0) {
                                                if (isPersian) "دستگاه نامحدود" else "∞ devices"
                                            } else {
                                                if (isPersian) "${lic.maxDevices} دستگاه" else "${lic.maxDevices} dev"
                                            }
                                        )
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OrcaTokens.MintNeon
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(OrcaTokens.CyanNeon.copy(alpha = 0.16f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = lic.code,
                                style = MaterialTheme.typography.labelSmall,
                                color = OrcaTokens.CyanNeon,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }

        if (activeProfile == null) {
            // Empty State Card: No active server selected
            item {
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { onOpenImport() },
                    shape = RoundedCornerShape(24.dp),
                    tint = OrcaTokens.GlassFillElevated,
                    borderBrush = OrcaTokens.GlassStrokeNeon,
                    borderWidth = 1.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(OrcaTokens.VioletElectric.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                tint = OrcaTokens.CyanNeon,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = if (isPersian) "هیچ سروری انتخاب نشده است" else "No Server Configured",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = OrcaTokens.TextPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (isPersian) "برای اتصال، لینک سابسکریپشن اضافه کنید یا از کلیپ‌بورد وارد کنید"
                            else "Add a subscription URL or import proxy configs (VLESS, VMess, Trojan, SS)",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Button(
                            onClick = onOpenImport,
                            colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text(
                                text = if (isPersian) "افزودن سرور / اشتراک" else "Add Server / Subscription",
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        } else {
            // Active Server Card
            item {
                val bestKnownDelay = activeProfile.realDelayMs.takeIf { it > 0 } ?: activeProfile.pingMs.takeIf { it > 0 }
                val latencyChipText = when {
                    isTestingLatency -> "…"
                    latencyDisplay != "--" -> latencyDisplay
                    bestKnownDelay != null -> "$bestKnownDelay ms"
                    else -> "--"
                }
                val chipColor = when {
                    bestKnownDelay != null && bestKnownDelay < 150 -> OrcaTokens.MintNeon
                    bestKnownDelay != null && bestKnownDelay < 350 -> OrcaTokens.CyanNeon
                    bestKnownDelay != null -> OrcaTokens.AmberNeon
                    else -> OrcaTokens.CyanNeon
                }

                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .clickable { onGoToProxies() },
                    shape = RoundedCornerShape(26.dp),
                    tint = OrcaTokens.GlassFillElevated,
                    borderBrush = if (connectionStatus == ConnectionStatus.Connected) {
                        OrcaTokens.ConnectedStrokeGradient
                    } else {
                        OrcaTokens.GlassStrokeActive
                    },
                    borderWidth = 1.dp
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.active_server),
                                style = MaterialTheme.typography.labelMedium,
                                color = OrcaTokens.TextSecondary
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(OrcaTokens.VioletNeon.copy(alpha = 0.2f))
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = activeProfile.protocol.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = OrcaTokens.VioletElectric,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(OrcaTokens.CyanNeon.copy(alpha = 0.16f))
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    val transportDisplay = when (activeProfile.transport) {
                                        TransportType.SPLIT_HTTP -> "XHTTP"
                                        TransportType.HTTP_UPGRADE -> "HTTPUpgrade"
                                        else -> activeProfile.transport.name
                                    }
                                    Text(
                                        text = "$transportDisplay • ${activeProfile.security.name}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = OrcaTokens.CyanNeon,
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White.copy(alpha = 0.06f))
                                        .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(text = flagAndCode?.first ?: "🌐", fontSize = 24.sp)
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = activeProfile.name,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = OrcaTokens.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${activeProfile.serverAddress}:${activeProfile.serverPort}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = OrcaTokens.TextTertiary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                GlassSurface(
                                    modifier = Modifier.clip(RoundedCornerShape(12.dp)),
                                    shape = RoundedCornerShape(12.dp),
                                    tint = chipColor.copy(alpha = 0.14f),
                                    borderBrush = Brush.horizontalGradient(
                                        listOf(chipColor.copy(alpha = 0.5f), chipColor.copy(alpha = 0.2f))
                                    ),
                                    borderWidth = 0.8.dp
                                ) {
                                    Text(
                                        text = latencyChipText,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = chipColor,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = stringResource(R.string.nav_servers),
                                    tint = OrcaTokens.TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
        }

        // Always-available Home Quick Import Bar (Single Server / Subscription URL / Camera QR / Gallery QR)
        item {
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_quick_import_card"),
                shape = RoundedCornerShape(22.dp),
                tint = OrcaTokens.GlassFill,
                borderBrush = OrcaTokens.GlassStrokeGradient,
                borderWidth = 1.dp
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isPersian) "افزودن سریع سرور و سابسکریپشن" else "Quick Import • Node / Sub / QR",
                            style = MaterialTheme.typography.labelLarge,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onQuickPasteClipboard)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .testTag("home_paste_clipboard_btn"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentPaste,
                                contentDescription = if (isPersian) "چسباندن از کلیپ‌بورد" else "Paste from clipboard",
                                tint = OrcaTokens.MintNeon,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isPersian) "کلیپ‌بورد" else "Paste",
                                style = MaterialTheme.typography.labelSmall,
                                color = OrcaTokens.MintNeon,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HomeImportChip(
                            icon = Icons.Filled.Link,
                            label = if (isPersian) "لینک / ساب" else "Link / Sub",
                            accent = OrcaTokens.VioletElectric,
                            modifier = Modifier.weight(1f),
                            testTag = "home_import_link_btn",
                            onClick = onOpenImport
                        )
                        HomeImportChip(
                            icon = Icons.Filled.QrCodeScanner,
                            label = if (isPersian) "اسکن QR" else "Scan QR",
                            accent = OrcaTokens.CyanNeon,
                            modifier = Modifier.weight(1f),
                            testTag = "home_scan_qr_btn",
                            onClick = onScanQr
                        )
                        HomeImportChip(
                            icon = Icons.Filled.PhotoLibrary,
                            label = if (isPersian) "QR گالری" else "Gallery QR",
                            accent = OrcaTokens.MintNeon,
                            modifier = Modifier.weight(1f),
                            testTag = "home_gallery_qr_btn",
                            onClick = onPickGalleryQr
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        // Compact Status Pills: Health/Failover, Anti-DPI Fragment+uTLS, Multi-Hop Chain
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusFeaturePill(
                    label = when {
                        isFailoverInProgress -> if (isPersian) "در حال سوییچ خودکار…" else "Failover Scanning…"
                        appSettings.isAutoFailover -> if (isPersian) "سلامت $connectionHealthScore% • Failover" else "Health $connectionHealthScore% • Failover"
                        else -> if (isPersian) "سلامت $connectionHealthScore%" else "Health $connectionHealthScore%"
                    },
                    accent = when {
                        isFailoverInProgress -> OrcaTokens.CyanNeon
                        connectionHealthScore >= 75 -> OrcaTokens.MintNeon
                        else -> OrcaTokens.MagentaNeon
                    },
                    testTag = "home_health_pill",
                    onClick = onQuickTest
                )

                StatusFeaturePill(
                    label = buildString {
                        if (appSettings.isMuxEnabled) append("Mux(${appSettings.muxConcurrency}) • ")
                        if (appSettings.isGamingModeEnabled) append(if (isPersian) "گیمینگ • " else "Gaming • ")
                        if (appSettings.isFragmentEnabled) {
                            append("Fragment (${appSettings.fragmentPackets}) • ")
                        }
                        append("uTLS: ${appSettings.utlsFingerprint}")
                    },
                    accent = when {
                        appSettings.isGamingModeEnabled || appSettings.isMuxEnabled -> OrcaTokens.MintNeon
                        appSettings.isFragmentEnabled -> OrcaTokens.CyanNeon
                        else -> OrcaTokens.VioletElectric
                    },
                    testTag = "home_antidpi_pill",
                    onClick = onOpenAntiDpi
                )

                StatusFeaturePill(
                    label = if (appSettings.isMultiHopEnabled && !relayProfileName.isNullOrBlank()) {
                        "Chain: $relayProfileName ➔ Exit"
                    } else if (isPersian) {
                        "زنجیره چندلایه: خاموش"
                    } else {
                        "Multi-Hop: Off"
                    },
                    accent = if (appSettings.isMultiHopEnabled && !relayProfileName.isNullOrBlank()) OrcaTokens.MintNeon else OrcaTokens.TextSecondary,
                    testTag = "home_multihop_pill",
                    onClick = onOpenMultiHop
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        // Quick Action Chips Section
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickActionButton(
                        icon = Icons.Filled.Refresh,
                        label = stringResource(R.string.quick_test),
                        accent = OrcaTokens.CyanNeon,
                        modifier = Modifier.weight(1f),
                        onClick = onQuickTest
                    )
                    QuickActionButton(
                        icon = Icons.Filled.AutoAwesome,
                        label = stringResource(R.string.auto_select_best),
                        accent = OrcaTokens.MintNeon,
                        modifier = Modifier.weight(1f),
                        onClick = onAutoSelectBest
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    QuickActionButton(
                        icon = Icons.Filled.Speed,
                        label = stringResource(R.string.tools_speedtest),
                        accent = OrcaTokens.VioletElectric,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenSpeedTest
                    )
                    QuickActionButton(
                        icon = Icons.Filled.Public,
                        label = stringResource(R.string.tools_ip_check),
                        accent = OrcaTokens.MagentaNeon,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenIpLeak
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Developer Credit Footer linked to GitHub
        item {
            val githubUrl = "https://github.com/AMIRTHRI"
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable {
                        runCatching { uriHandler.openUri(githubUrl) }.onFailure {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(githubUrl)))
                            }
                        }
                    }
                    .testTag("developer_github_footer"),
                shape = RoundedCornerShape(18.dp),
                tint = OrcaTokens.GlassFill,
                borderBrush = Brush.horizontalGradient(
                    listOf(OrcaTokens.CyanNeon.copy(alpha = 0.35f), OrcaTokens.VioletElectric.copy(alpha = 0.35f))
                ),
                borderWidth = 0.9.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Code,
                        contentDescription = "GitHub",
                        tint = OrcaTokens.CyanNeon,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "PROGRAMMER : AMIR TAHERI",
                            style = MaterialTheme.typography.labelLarge,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        Text(
                            text = "github.com/AMIRTHRI",
                            style = MaterialTheme.typography.labelSmall,
                            color = OrcaTokens.CyanNeon,
                            fontSize = 11.sp
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun HomeImportChip(
    icon: ImageVector,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.14f))
            .border(0.9.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp)
            .testTag(testTag),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accent,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = OrcaTokens.TextPrimary,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SpeedMetric(
    icon: ImageVector,
    label: String,
    value: String,
    accentColor: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = OrcaTokens.TextSecondary
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            color = accentColor,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun QuickActionButton(
    icon: ImageVector,
    label: String,
    accent: Color = OrcaTokens.VioletElectric,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    GlassSurface(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        tint = OrcaTokens.GlassFill,
        borderBrush = Brush.linearGradient(
            listOf(accent.copy(alpha = 0.35f), Color.White.copy(alpha = 0.14f))
        ),
        borderWidth = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Start
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = OrcaTokens.TextPrimary,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun StatusFeaturePill(
    label: String,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    GlassSurface(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        tint = OrcaTokens.GlassFill,
        borderBrush = Brush.horizontalGradient(
            listOf(accent.copy(alpha = 0.45f), Color.White.copy(alpha = 0.12f))
        ),
        borderWidth = 0.9.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = OrcaTokens.TextPrimary,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DoctorActionChip(
    label: String,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.16f))
            .border(0.9.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.SwapHoriz,
            contentDescription = label,
            tint = accent,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = OrcaTokens.TextPrimary,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun RoutingScreen(
    selectedMode: Int = 2,
    onSelectMode: (Int) -> Unit = {},
    onOpenSplitTunnel: () -> Unit = {},
    onOpenCustomRules: () -> Unit = {},
    onOpenDns: () -> Unit = {},
    onOpenAntiDpi: () -> Unit = {},
    onOpenMultiHop: () -> Unit = {},
    onOpenGeoManagement: () -> Unit = {},
    onToggleBlockQuic: (Boolean) -> Unit = {},
    onToggleAdBlock: (Boolean) -> Unit = {},
    onSelectTestUrl: (String) -> Unit = {},
    selectedDns: String = "Cloudflare (DoH)",
    appSettings: OrcaAppSettings = OrcaAppSettings(),
    relayProfileName: String? = null,
    isPersian: Boolean = false
) {
    val context = LocalContext.current
    val geoStatuses = remember(appSettings.geoLastUpdatedMs) {
        GeoAssetManager.getAssetFileStatuses(context)
    }
    val hasUnhealthyCoreGeo = remember(geoStatuses) {
        geoStatuses.any { (it.fileName == "geoip.dat" || it.fileName == "geosite.dat") && !it.isHealthy }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (hasUnhealthyCoreGeo) {
            item {
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("routing_geo_warning_banner"),
                    shape = RoundedCornerShape(20.dp),
                    tint = OrcaTokens.AmberNeon.copy(alpha = 0.14f),
                    borderBrush = Brush.horizontalGradient(
                        listOf(OrcaTokens.AmberNeon.copy(alpha = 0.7f), OrcaTokens.RoseNeon.copy(alpha = 0.3f))
                    ),
                    borderWidth = 1.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.WarningAmber,
                                contentDescription = null,
                                tint = OrcaTokens.AmberNeon,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (isPersian) "فایل‌های GeoIP/GeoSite ناقص هستند" else "GeoIP / GeoSite Assets Incomplete",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = OrcaTokens.TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (isPersian) "قوانین پیش‌فرض با دامنه‌های پایه ایمن کار می‌کنند؛ برای دقت کامل آپدیت کنید."
                                    else "Safe fallback active; update mirrors for full Geo matching.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OrcaTokens.TextSecondary
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onOpenGeoManagement,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("routing_geo_fix_btn"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.AmberNeon)
                        ) {
                            Text(
                                text = if (isPersian) "اصلاح" else "Fix",
                                color = OrcaTokens.BgVoid,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
        item {
            Text(
                text = stringResource(R.string.routing_mode),
                style = MaterialTheme.typography.headlineLarge,
                color = OrcaTokens.TextPrimary,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isPersian) "نحوه تفکیک ترافیک داخلی، شبکه محلی و سایت‌های فیلترشده را انتخاب کنید."
                else "Choose how device network requests are divided between proxy and direct routes.",
                style = MaterialTheme.typography.bodySmall,
                color = OrcaTokens.TextSecondary
            )
        }

        item {
            RoutingOptionCard(
                title = stringResource(R.string.route_bypass_iran),
                subtitle = if (isPersian) "دسترسی مستقیم به دامنه‌ها و آی‌پی‌های ایران، عبور پرسرعت برای سایت‌های مسدودشده"
                else "Direct access for internal domains/IPs, high-speed tunnel for blocked sites",
                selected = selectedMode == 2,
                onClick = { onSelectMode(2) }
            )
        }

        item {
            RoutingOptionCard(
                title = stringResource(R.string.route_bypass_lan),
                subtitle = if (isPersian) "عبور کل اینترنت از پروکسی و حفظ دسترسی مستقیم شبکه محلی"
                else "Route all internet through proxy, keep local private network direct",
                selected = selectedMode == 1,
                onClick = { onSelectMode(1) }
            )
        }

        item {
            RoutingOptionCard(
                title = stringResource(R.string.route_global),
                subtitle = if (isPersian) "تمام ترافیک دستگاه بدون استثنا از هسته پروکسی عبور می‌کند"
                else "All traffic routed through the active proxy core",
                selected = selectedMode == 0,
                onClick = { onSelectMode(0) }
            )
        }

        item {
            RoutingOptionCard(
                title = stringResource(R.string.route_custom),
                subtitle = if (isPersian) "قوانین دامنه و IP بر پایه پایگاه داده GeoSite و GeoIP"
                else "Domain & IP rules with GeoSite / GeoIP routing definitions",
                selected = selectedMode == 3,
                onClick = { onSelectMode(3) }
            )
        }

        // Custom Bypass / Direct / Proxy / Block Rules Editor Card
        item {
            val directCount = appSettings.customDirectRules.size
            val proxyCount = appSettings.customProxyRules.size
            val blockCount = appSettings.customBlockRules.size
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onOpenCustomRules)
                    .testTag("routing_custom_rules_card"),
                shape = RoundedCornerShape(20.dp),
                tint = OrcaTokens.GlassFill,
                borderWidth = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isPersian) "ویرایشگر قوانین بایپس و فیلتر دامنه/IP" else "Custom Domain / IP Bypass Rules",
                            style = MaterialTheme.typography.titleSmall,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (isPersian) {
                                "مستقیم: $directCount • پروکسی: $proxyCount • مسدود: $blockCount"
                            } else {
                                "Direct: $directCount • Proxy: $proxyCount • Block: $blockCount"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.VioletElectric
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Rule,
                        contentDescription = null,
                        tint = OrcaTokens.VioletElectric
                    )
                }
            }
        }

        // Interactive Live Route Inspector / Simulator
        item {
            RouteInspectorCard(
                appSettings = appSettings,
                isPersian = isPersian
            )
        }

        // Built-in Ad & Tracker Shield Card
        item {
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { onToggleAdBlock(!appSettings.isAdBlockEnabled) }
                    .testTag("routing_adblock_card"),
                shape = RoundedCornerShape(20.dp),
                tint = OrcaTokens.GlassFill,
                borderBrush = if (appSettings.isAdBlockEnabled) OrcaTokens.ConnectedStrokeGradient else OrcaTokens.GlassStrokeGradient,
                borderWidth = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(
                                    (if (appSettings.isAdBlockEnabled) OrcaTokens.MintNeon else OrcaTokens.VioletElectric).copy(alpha = 0.16f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = null,
                                tint = if (appSettings.isAdBlockEnabled) OrcaTokens.MintNeon else OrcaTokens.VioletElectric,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = if (isPersian) "سپر مسدودسازی تبلیغات و ردیاب‌ها" else "Built-in Ad & Tracker Shield",
                                style = MaterialTheme.typography.titleSmall,
                                color = OrcaTokens.TextPrimary,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (appSettings.isAdBlockEnabled) {
                                    if (isPersian) "فعال • مسدودسازی geosite:category-ads-all و ردیاب‌ها"
                                    else "Active • Blocking geosite:category-ads-all & ad trackers"
                                } else {
                                    if (isPersian) "خاموش • با یک لمس تبلیغات را درون تونل مسدود کنید"
                                    else "Off • Block ad & telemetry domains in Xray core"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (appSettings.isAdBlockEnabled) OrcaTokens.MintNeon else OrcaTokens.TextSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = appSettings.isAdBlockEnabled,
                        onCheckedChange = { onToggleAdBlock(it) },
                        modifier = Modifier.testTag("routing_adblock_switch")
                    )
                }
            }
        }

        // Latency Probe Endpoint Selector Card
        item {
            val probeEndpoints = listOf(
                ("Google 204" to "https://www.gstatic.com/generate_204"),
                ("Cloudflare 204" to "https://cp.cloudflare.com/generate_204"),
                ("Firefox Portal" to "https://detectportal.firefox.com/success.txt"),
                ("HTTP 204" to "http://www.gstatic.com/generate_204")
            )
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("routing_probe_endpoint_card"),
                shape = RoundedCornerShape(20.dp),
                tint = OrcaTokens.GlassFill,
                borderWidth = 1.dp
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = if (isPersian) "سرور تست پینگ واقعی (Probe URL)" else "Real-Delay Probe Endpoint",
                        style = MaterialTheme.typography.titleSmall,
                        color = OrcaTokens.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (isPersian) "اگر روی CDN خطای EOF می‌بینید، Cloudflare 204 یا Firefox را انتخاب کنید."
                        else "Switch to Cloudflare 204 or Firefox if gstatic returns EOF on your CDN.",
                        style = MaterialTheme.typography.bodySmall,
                        color = OrcaTokens.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        probeEndpoints.forEach { (label, url) ->
                            val isSelected = appSettings.testUrl.equals(url, ignoreCase = true)
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isSelected) OrcaTokens.CyanNeon.copy(alpha = 0.2f)
                                        else Color.White.copy(alpha = 0.06f)
                                    )
                                    .border(
                                        width = 0.9.dp,
                                        color = if (isSelected) OrcaTokens.CyanNeon.copy(alpha = 0.65f)
                                        else Color.White.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable { onSelectTestUrl(url) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testTag("probe_endpoint_${label.lowercase().replace(' ', '_')}"),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) OrcaTokens.CyanNeon else OrcaTokens.TextSecondary,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }

        // Split Tunneling Card
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.per_app_proxy),
                style = MaterialTheme.typography.titleMedium,
                color = OrcaTokens.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onOpenSplitTunnel),
                shape = RoundedCornerShape(20.dp),
                tint = OrcaTokens.GlassFill,
                borderWidth = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.split_tunnel_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (isPersian) "تنظیم استثنا برای برنامه‌های بانکی، تاکسی اینترنتی و اپلیکیشن‌های داخلی"
                            else "Configure bypass rules for apps (Banking, Ride, Local)",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.CyanNeon
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.FilterList,
                        contentDescription = null,
                        tint = OrcaTokens.CyanNeon
                    )
                }
            }
        }

        // Custom DNS Card
        item {
            Text(
                text = stringResource(R.string.tools_dns_settings),
                style = MaterialTheme.typography.titleMedium,
                color = OrcaTokens.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onOpenDns),
                shape = RoundedCornerShape(20.dp),
                tint = OrcaTokens.GlassFill,
                borderWidth = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.dns_dialog_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (isPersian) "فعال: $selectedDns" else "Active: $selectedDns",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.MintNeon
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.Dns,
                        contentDescription = null,
                        tint = OrcaTokens.MintNeon
                    )
                }
            }
        }

        // Anti-DPI Fragment & uTLS Card
        item {
            Text(
                text = stringResource(R.string.anti_dpi_title),
                style = MaterialTheme.typography.titleMedium,
                color = OrcaTokens.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onOpenAntiDpi)
                    .testTag("routing_antidpi_card"),
                shape = RoundedCornerShape(20.dp),
                tint = OrcaTokens.GlassFill,
                borderWidth = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.anti_dpi_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = buildString {
                                if (appSettings.isMuxEnabled) append("Mux(${appSettings.muxConcurrency}) • ")
                                if (appSettings.isGamingModeEnabled) append(if (isPersian) "حالت گیمینگ • " else "Gaming • ")
                                append(
                                    if (appSettings.isFragmentEnabled) {
                                        "Fragment: ${appSettings.fragmentPackets} (${appSettings.fragmentLength}) • uTLS: ${appSettings.utlsFingerprint}"
                                    } else {
                                        "Fragment: ${if (isPersian) "خاموش" else "Off"} • uTLS: ${appSettings.utlsFingerprint}"
                                    }
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.VioletElectric
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = OrcaTokens.VioletElectric
                    )
                }
            }
        }

        // Multi-Hop Chain Proxy Card
        item {
            Text(
                text = stringResource(R.string.multi_hop_title),
                style = MaterialTheme.typography.titleMedium,
                color = OrcaTokens.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onOpenMultiHop)
                    .testTag("routing_multihop_card"),
                shape = RoundedCornerShape(20.dp),
                tint = OrcaTokens.GlassFill,
                borderWidth = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.multi_hop_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (appSettings.isMultiHopEnabled && !relayProfileName.isNullOrBlank()) {
                                "Active Chain: $relayProfileName ➔ Exit"
                            } else {
                                stringResource(R.string.multi_hop_desc)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (appSettings.isMultiHopEnabled) OrcaTokens.MintNeon else OrcaTokens.TextSecondary
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.Hub,
                        contentDescription = null,
                        tint = OrcaTokens.MintNeon
                    )
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (isPersian) "مسدودسازی پروتکل QUIC" else "Block QUIC (UDP:443)",
                style = MaterialTheme.typography.titleMedium,
                color = OrcaTokens.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { onToggleBlockQuic(!appSettings.blockQuic) },
                shape = RoundedCornerShape(20.dp),
                tint = OrcaTokens.GlassFill,
                borderWidth = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isPersian) "جلوگیری از افت سرعت YouTube و CDN با مسدود کردن QUIC" else "Force TCP Fallback by blocking UDP port 443",
                            style = MaterialTheme.typography.titleSmall,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (appSettings.blockQuic) (if (isPersian) "وضعیت: فعال (مسدود)" else "Status: Active (Blocked)") else (if (isPersian) "وضعیت: غیرفعال" else "Status: Disabled"),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (appSettings.blockQuic) OrcaTokens.MintNeon else OrcaTokens.TextSecondary
                        )
                    }
                    androidx.compose.material3.Switch(
                        checked = appSettings.blockQuic,
                        onCheckedChange = { onToggleBlockQuic(it) }
                    )
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.geo_data),
                style = MaterialTheme.typography.titleMedium,
                color = OrcaTokens.TextPrimary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(6.dp))
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onOpenGeoManagement)
                    .testTag("routing_geomanagement_card"),
                shape = RoundedCornerShape(20.dp),
                tint = OrcaTokens.GlassFill,
                borderWidth = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "geoip.dat & geosite.dat Manager",
                            style = MaterialTheme.typography.titleSmall,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (isPersian) "مدیریت فایل‌های مسیریابی، آپدیت از میرورها و تست قوانین" else "Manage routing databases, update mirrors & test rules",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.MintNeon
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.CloudDownload,
                        contentDescription = null,
                        tint = OrcaTokens.MintNeon
                    )
                }
            }
        }
    }
}

@Composable
fun RoutingOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        tint = if (selected) OrcaTokens.GlassFillElevated else OrcaTokens.GlassFill,
        borderBrush = if (selected) OrcaTokens.GlassStrokeActive else OrcaTokens.GlassStrokeGradient,
        borderWidth = if (selected) 1.5.dp else 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) OrcaTokens.CyanNeon else Color.White.copy(alpha = 0.16f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(OrcaTokens.BgVoid)
                    )
                }
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = OrcaTokens.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = OrcaTokens.TextSecondary
                )
            }
        }
    }
}

@Composable
fun ToolsScreen(
    isPersian: Boolean = false,
    onOpenCoreTest: () -> Unit = {},
    onOpenSpeedTest: () -> Unit = {},
    onOpenIpLeak: () -> Unit = {},
    onOpenBackup: () -> Unit = {},
    onOpenDns: () -> Unit = {}
) {
    val logs = remember { mutableStateListOf<String>() }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        CoreManager.logFlow.collect { newLog ->
            if (logs.size > 80) logs.removeAt(0)
            logs.add(newLog)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.nav_tools),
                style = MaterialTheme.typography.headlineLarge,
                color = OrcaTokens.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        }

        item {
            ToolCard(
                icon = Icons.Filled.VerifiedUser,
                title = if (isPersian) "تست کامل هسته Xray" else stringResource(R.string.tools_core_test),
                desc = if (isPersian) "بررسی بارگذاری هسته بومی، فایل‌های Geo، تولید کانفیگ و تست پینگ خروجی"
                else "Verify native Xray core, GeoIP/GeoSite assets, config validator & outbound probe",
                accent = OrcaTokens.MintNeon,
                onClick = onOpenCoreTest,
                modifier = Modifier.testTag("tools_core_test_card")
            )
        }

        item {
            ToolCard(
                icon = Icons.Filled.Speed,
                title = stringResource(R.string.tools_speedtest),
                desc = if (isPersian) "سنجش واقعی سرعت دانلود و آپلود از طریق تونل خروجی"
                else "Real outbound download/upload performance benchmark",
                accent = OrcaTokens.CyanNeon,
                onClick = onOpenSpeedTest
            )
        }

        item {
            ToolCard(
                icon = Icons.Filled.Radar,
                title = stringResource(R.string.radar_title),
                desc = if (isPersian) "بررسی آی‌پی عمومی، موقعیت جغرافیایی، نشت DNS و تست WebRTC"
                else "Real public IP/Geo/ASN, DoH latency, WebRTC STUN & Anti-DPI audit",
                accent = OrcaTokens.MintNeon,
                onClick = onOpenIpLeak
            )
        }

        item {
            ToolCard(
                icon = Icons.Filled.Dns,
                title = stringResource(R.string.tools_dns_settings),
                desc = if (isPersian) "تنظیم سرورهای امن DNS-over-HTTPS (DoH) ضد فیلترینگ"
                else "Encrypted DNS-over-HTTPS (DoH) resolver and anti-blocking servers",
                accent = OrcaTokens.VioletElectric,
                onClick = onOpenDns
            )
        }

        item {
            ToolCard(
                icon = Icons.Filled.Security,
                title = stringResource(R.string.tools_backup),
                desc = if (isPersian) "خروجی گرفتن و بازیابی تمام کانفیگ‌ها و اشتراک‌ها"
                else "Export and restore encrypted configurations and profiles",
                accent = OrcaTokens.MagentaNeon,
                onClick = onOpenBackup
            )
        }

        // Live Log Console
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.tools_logs),
                    style = MaterialTheme.typography.titleMedium,
                    color = OrcaTokens.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )

                Row {
                    TextButton(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = ClipData.newPlainText("Orca Logs", logs.joinToString("\n"))
                            clipboard.setPrimaryClip(clip)
                            Toast.makeText(context, context.getString(R.string.tools_copy_logs), Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Text(stringResource(R.string.tools_copy_logs), color = OrcaTokens.CyanNeon, fontSize = 12.sp)
                    }

                    TextButton(
                        onClick = { logs.clear() }
                    ) {
                        Text(stringResource(R.string.tools_clear_logs), color = OrcaTokens.MagentaNeon, fontSize = 12.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp),
                shape = RoundedCornerShape(20.dp),
                tint = OrcaTokens.GlassFillElevated,
                borderWidth = 1.dp
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    reverseLayout = true
                ) {
                    if (logs.isEmpty()) {
                        item {
                            Text(
                                text = "Engine logs will appear here when core starts...",
                                style = MaterialTheme.typography.labelSmall,
                                color = OrcaTokens.TextTertiary
                            )
                        }
                    } else {
                        items(logs.reversed()) { logLine ->
                            Text(
                                text = logLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = OrcaTokens.CyanNeon,
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ToolCard(
    icon: ImageVector,
    title: String,
    desc: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {}
) {
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        tint = OrcaTokens.GlassFill,
        borderWidth = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = OrcaTokens.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = OrcaTokens.TextSecondary
                )
            }
        }
    }
}

@Composable
fun SettingsScreen(
    isPersian: Boolean,
    appSettings: OrcaAppSettings,
    relayProfileName: String? = null,
    isSignedIn: Boolean = true,
    userDisplayName: String = "",
    userEmail: String = "",
    isAdmin: Boolean = false,
    onOpenAdminPanel: () -> Unit = {},
    onOpenLicenseActivation: () -> Unit = {},
    onClearLicense: () -> Unit = {},
    cloudProfilesState: CloudUiState<List<com.example.data.remote.CloudProfile>> = CloudUiState.Loading,
    cloudSubsCount: Int = 0,
    isCloudSyncing: Boolean = false,
    syncMessage: String? = null,
    onSyncCloudNow: () -> Unit = {},
    onResetLocalToCloudNow: () -> Unit = {},
    onSignOut: () -> Unit = {},
    onToggleLanguage: () -> Unit,
    onToggleKillSwitch: (Boolean) -> Unit,
    onToggleAutoReconnect: (Boolean) -> Unit,
    onToggleAutoFailover: (Boolean) -> Unit = {},
    onToggleAutoSelectBest: (Boolean) -> Unit = {},
    onToggleGlassEffects: (Boolean) -> Unit,
    onToggleCoreBackend: () -> Unit,
    onOpenAntiDpi: () -> Unit = {},
    onOpenMultiHop: () -> Unit = {},
    onResetDatabase: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.nav_settings),
                style = MaterialTheme.typography.headlineLarge,
                color = OrcaTokens.TextPrimary,
                fontWeight = FontWeight.Bold
            )
        }

        // Admin Panel Entry (visible strictly for authorized Admin account)
        if (isAdmin) {
            item {
                SettingsCategoryHeader(if (isPersian) "مدیریت ادمین" else "Admin Control")
            }
            item {
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable(onClick = onOpenAdminPanel)
                        .testTag("settings_admin_panel_card"),
                    shape = RoundedCornerShape(22.dp),
                    tint = OrcaTokens.GlassFillElevated,
                    borderBrush = OrcaTokens.GlassStrokeActive,
                    borderWidth = 1.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(OrcaTokens.VioletNeon.copy(alpha = 0.22f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AdminPanelSettings,
                                    contentDescription = null,
                                    tint = OrcaTokens.CyanNeon,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = if (isPersian) "مرکز مدیریت جامع پنل‌ها و ربات" else "OrcaNet Admin Command Center",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = OrcaTokens.TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (isPersian) "پنل‌های پاسارگاد/ربکا/سنایی/YouPanel • ساخت اکانت • لایسنس • ربات تلگرام"
                                    else "Multi-panel sync, account provisioning, licenses & Telegram Bot",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OrcaTokens.MintNeon
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = if (isPersian) "باز کردن پنل مدیریت" else "Open admin panel",
                            tint = OrcaTokens.CyanNeon
                        )
                    }
                }
            }
        }

        // License Key Section (Gmail-free activation & status)
        item {
            SettingsCategoryHeader(if (isPersian) "لایسنس و اشتراک بدون جیمیل" else "License Key Access")
        }
        item {
            val activeLic = appSettings.activeLicense
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_license_card"),
                shape = RoundedCornerShape(22.dp),
                tint = OrcaTokens.GlassFillElevated,
                borderBrush = Brush.horizontalGradient(
                    listOf(OrcaTokens.MintNeon.copy(alpha = 0.6f), OrcaTokens.CyanNeon.copy(alpha = 0.25f))
                ),
                borderWidth = 1.dp
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (activeLic.isActive) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = activeLic.title.ifBlank { if (isPersian) "لایسنس فعال" else "Active License" },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = OrcaTokens.TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${activeLic.code} • ${LicenseManager.formatBytes(activeLic.trafficLimitBytes)} • ${if (activeLic.maxDevices <= 0) "∞" else activeLic.maxDevices} ${if (isPersian) "دستگاه" else "devices"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OrcaTokens.MintNeon
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onOpenLicenseActivation,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("settings_change_license_button"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Filled.Key, contentDescription = null, tint = OrcaTokens.MintNeon, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isPersian) "تغییر کلید" else "Switch Key",
                                    color = OrcaTokens.MintNeon
                                )
                            }
                            TextButton(
                                onClick = onClearLicense,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("settings_clear_license_button")
                            ) {
                                Text(
                                    text = if (isPersian) "حذف لایسنس" else "Remove",
                                    color = OrcaTokens.RoseNeon
                                )
                            }
                        }
                    } else {
                        Text(
                            text = if (isPersian) "فعال‌سازی با کد لایسنس (بدون نیاز به جیمیل)" else "Activate via License Key",
                            style = MaterialTheme.typography.titleMedium,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isPersian) {
                                "اگر لایسنس ORCA1 یا کد اشتراک از ادمین دریافت کرده‌اید، بدون خطای 403 و بدون حساب گوگل سرورها را اضافه کنید."
                            } else {
                                "Paste an ORCA1-... or ORCA-XXXX-XXXX license code from admin to import servers instantly without Gmail."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.TextSecondary
                        )
                        Button(
                            onClick = onOpenLicenseActivation,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_activate_license_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.MintNeon)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Key,
                                contentDescription = null,
                                tint = OrcaTokens.BgVoid,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isPersian) "وارد کردن کد لایسنس" else "Enter License Key",
                                color = OrcaTokens.BgVoid,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Cloud Account & Firestore Sync Section
        item {
            SettingsCategoryHeader(if (isPersian) "حساب ابری و همگام‌سازی" else "Cloud Account & Sync")
        }

        item {
            val cloudNodeCount = (cloudProfilesState as? CloudUiState.Success)?.data?.size
            val cloudErrorMsg = (cloudProfilesState as? CloudUiState.Error)?.message
            var offlineAuthError by remember { mutableStateOf<String?>(null) }

            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_cloud_sync_card"),
                shape = RoundedCornerShape(22.dp),
                tint = OrcaTokens.GlassFillElevated,
                borderBrush = if (cloudErrorMsg != null || offlineAuthError != null) OrcaTokens.ErrorStrokeGradient else OrcaTokens.GlassStrokeActive,
                borderWidth = 1.dp
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    if (!isSignedIn) {
                        Text(
                            text = if (isPersian) "حالت آفلاین (بدون همگام‌سازی ابری)" else "Offline Mode (Local VPN Only)",
                            style = MaterialTheme.typography.titleMedium,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (isPersian) {
                                "اگر بدون VPN با خطای 403 گوگل مواجه شدید، ابتدا سرور خود را اضافه و VPN را متصل کنید و سپس اینجا با حساب گوگل وارد شوید."
                            } else {
                                "If Google Auth is blocked before connecting VPN (HTTP 403), connect your VPN first and then sign in with Google below."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.TextSecondary
                        )
                        if (!offlineAuthError.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = offlineAuthError ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = OrcaTokens.RoseNeon
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        GoogleSignInButton(
                            isPersian = isPersian,
                            onAuthSuccess = { offlineAuthError = null },
                            onAuthError = { msg -> offlineAuthError = msg }
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(OrcaTokens.CyanNeon.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CloudDone,
                                        contentDescription = null,
                                        tint = OrcaTokens.CyanNeon,
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = userDisplayName.ifBlank {
                                            if (isPersian) "کاربر اوکانت" else "OrcaNet Account"
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = OrcaTokens.TextPrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (userEmail.isNotBlank()) {
                                        Text(
                                            text = userEmail,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = OrcaTokens.TextSecondary
                                        )
                                    }
                                }
                            }

                            IconButton(
                                onClick = onSignOut,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("sign_out_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Logout,
                                    contentDescription = if (isPersian) "خروج از حساب" else "Sign out",
                                    tint = OrcaTokens.RoseNeon
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = when {
                                cloudErrorMsg != null -> cloudErrorMsg
                                cloudNodeCount != null -> if (isPersian) {
                                    "ذخیره ابری: $cloudNodeCount سرور • $cloudSubsCount اشتراک"
                                } else {
                                    "Cloud synced: $cloudNodeCount server(s) • $cloudSubsCount subscription(s)"
                                }
                                else -> if (isPersian) "در حال اتصال به پایگاه داده ابری…" else "Connecting to Cloud Firestore…"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (cloudErrorMsg != null) OrcaTokens.RoseNeon else OrcaTokens.MintNeon
                        )

                        if (!syncMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = syncMessage,
                                style = MaterialTheme.typography.labelSmall,
                                color = OrcaTokens.CyanNeon
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Button(
                            onClick = onSyncCloudNow,
                            enabled = !isCloudSyncing,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("cloud_sync_now_button"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon)
                        ) {
                            if (isCloudSyncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.CloudSync,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isPersian) "همگام‌سازی فوری با فضای ابری" else "Sync Now with Cloud",
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        OutlinedButton(
                            onClick = onResetLocalToCloudNow,
                            enabled = !isCloudSyncing,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("cloud_reset_to_cloud_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CloudDownload,
                                contentDescription = null,
                                tint = OrcaTokens.CyanNeon,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isPersian) "دریافت تمیز از ابر (حذف موارد پاک‌شده)" else "Mirror Cloud Only (Clear Removed)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = OrcaTokens.CyanNeon
                            )
                        }
                    }
                }
            }
        }

        // Language & UI Section
        item {
            SettingsCategoryHeader(stringResource(R.string.pref_category_interface))
        }

        item {
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onToggleLanguage),
                shape = RoundedCornerShape(20.dp),
                tint = OrcaTokens.GlassFill,
                borderWidth = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.pref_language),
                            style = MaterialTheme.typography.titleMedium,
                            color = OrcaTokens.TextPrimary
                        )
                        Text(
                            text = if (isPersian) stringResource(R.string.pref_language_fa) else stringResource(R.string.pref_language_en),
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.VioletElectric
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.Language,
                        contentDescription = null,
                        tint = OrcaTokens.CyanNeon
                    )
                }
            }
        }

        item {
            SettingsToggleCard(
                title = stringResource(R.string.pref_glass_effect),
                subtitle = stringResource(R.string.pref_glass_desc),
                checked = appSettings.isGlassEffects,
                onCheckedChange = onToggleGlassEffects
            )
        }

        // Engine & Core Section
        item {
            SettingsCategoryHeader(stringResource(R.string.pref_category_engine))
        }

        item {
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onToggleCoreBackend),
                shape = RoundedCornerShape(20.dp),
                tint = OrcaTokens.GlassFill,
                borderWidth = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.pref_core_type),
                            style = MaterialTheme.typography.titleMedium,
                            color = OrcaTokens.TextPrimary
                        )
                        Text(
                            text = if (appSettings.coreBackend == com.example.data.preferences.CoreBackend.XRAY)
                                "Tap to switch to sing-box"
                            else
                                "Tap to switch to Xray-core",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.CyanNeon
                        )
                    }
                    Text(
                        text = if (appSettings.coreBackend == com.example.data.preferences.CoreBackend.XRAY)
                            "Xray v26.11.9"
                        else
                            "Xray v26.11.9 (Compat)",
                        style = MaterialTheme.typography.labelMedium,
                        color = OrcaTokens.MintNeon,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // VPN & Network
        item {
            SettingsCategoryHeader(stringResource(R.string.pref_category_vpn))
        }

        item {
            SettingsToggleCard(
                title = stringResource(R.string.pref_kill_switch),
                subtitle = if (isPersian) "قطع کامل اینترنت دستگاه در صورت قطع ناگهانی تونل VPN"
                else "Block device network if VPN connection drops unexpectedly",
                checked = appSettings.isKillSwitch,
                onCheckedChange = onToggleKillSwitch
            )
        }

        item {
            SettingsToggleCard(
                title = stringResource(R.string.pref_auto_reconnect),
                subtitle = if (isPersian) "اتصال فوری به بهترین نود بعدی در صورت اختلال یا قطع اتصال"
                else "Instantly switch to next optimal node on connection timeout",
                checked = appSettings.isAutoReconnect,
                onCheckedChange = onToggleAutoReconnect
            )
        }

        item {
            SettingsToggleCard(
                title = stringResource(R.string.pref_auto_failover),
                subtitle = stringResource(R.string.pref_auto_failover_desc),
                checked = appSettings.isAutoFailover,
                onCheckedChange = onToggleAutoFailover
            )
        }

        item {
            SettingsToggleCard(
                title = if (isPersian) "انتخاب خودکار بهترین سرور" else "Auto-Select Best Server",
                subtitle = if (isPersian) "امکان استفاده از دکمه انتخاب سریع بهترین نود در صفحه اصلی"
                else "Enable quick button to pick and route through the fastest node on Home",
                checked = appSettings.isAutoSelectBestEnabled,
                onCheckedChange = onToggleAutoSelectBest
            )
        }

        item {
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onOpenAntiDpi)
                    .testTag("settings_antidpi_card"),
                shape = RoundedCornerShape(20.dp),
                tint = OrcaTokens.GlassFill,
                borderWidth = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.anti_dpi_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = OrcaTokens.TextPrimary
                        )
                        Text(
                            text = buildString {
                                if (appSettings.isMuxEnabled) append("Mux(${appSettings.muxConcurrency}) • ")
                                if (appSettings.isGamingModeEnabled) append(if (isPersian) "گیمینگ • " else "Gaming • ")
                                append(
                                    if (appSettings.isFragmentEnabled) {
                                        "Fragment: ${appSettings.fragmentPackets} • uTLS: ${appSettings.utlsFingerprint}"
                                    } else {
                                        "uTLS: ${appSettings.utlsFingerprint} • ${if (isPersian) "تنظیم بهینه‌ساز" else "Tap to configure"}"
                                    }
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.CyanNeon
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.Security,
                        contentDescription = null,
                        tint = OrcaTokens.VioletElectric
                    )
                }
            }
        }

        item {
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onOpenMultiHop)
                    .testTag("settings_multihop_card"),
                shape = RoundedCornerShape(20.dp),
                tint = OrcaTokens.GlassFill,
                borderWidth = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.multi_hop_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = OrcaTokens.TextPrimary
                        )
                        Text(
                            text = if (appSettings.isMultiHopEnabled && !relayProfileName.isNullOrBlank()) {
                                "Relay: $relayProfileName ➔ Exit"
                            } else {
                                if (isPersian) "تک‌لایه • برای افزودن سرور رله میانی لمس کنید"
                                else "Single-Hop • Tap to chain Relay server"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.MintNeon
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.Hub,
                        contentDescription = null,
                        tint = OrcaTokens.MintNeon
                    )
                }
            }
        }

        // Database Maintenance
        item {
            SettingsCategoryHeader(if (isPersian) "پشتیبان‌گیری و سرورها" else "Database & Profiles")
        }

        item {
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onResetDatabase),
                shape = RoundedCornerShape(20.dp),
                tint = OrcaTokens.GlassFill,
                borderWidth = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (isPersian) "سلامت پایگاه داده کانفیگ‌ها" else "Sample Profiles",
                            style = MaterialTheme.typography.titleMedium,
                            color = OrcaTokens.TextPrimary
                        )
                        Text(
                            text = if (isPersian) "بررسی ساختار پیکربندی‌های ذخیره شده Xray" else "Verify default Xray & Proxy configurations",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.TextSecondary
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = OrcaTokens.CyanNeon
                    )
                }
            }
        }

        // System Integration & Shortcuts
        item {
            SettingsCategoryHeader(if (isPersian) "یکپارچه‌سازی سیستم و میانبر" else "System Integration & Shortcuts")
        }

        item {
            val settingsContext = LocalContext.current
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val statusBarManager = settingsContext.getSystemService(StatusBarManager::class.java)
                            statusBarManager?.requestAddTileService(
                                ComponentName(settingsContext, OrcaTileService::class.java),
                                settingsContext.getString(R.string.app_name),
                                android.graphics.drawable.Icon.createWithResource(
                                    settingsContext,
                                    R.drawable.orca_icon_1792753208031
                                ),
                                settingsContext.mainExecutor
                            ) { resultCode ->
                                val msg = when (resultCode) {
                                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                                        if (isPersian) "کاشی اورکانت به نوار تنظیمات سریع اضافه شد" else "OrcaNet Quick Settings Tile added!"
                                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                                        if (isPersian) "این کاشی از قبل در نوار تنظیمات سریع وجود دارد" else "Quick Settings Tile is already added"
                                    else -> null
                                }
                                if (msg != null) {
                                    Toast.makeText(settingsContext, msg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        } else {
                            Toast.makeText(
                                settingsContext,
                                if (isPersian) "نوار اعلان را به پایین بکشید، ویرایش (مداد) را بزنید و کاشی OrcaNet را بکشید"
                                else "Pull down Quick Settings, tap Edit, and drag OrcaNet tile into active tiles",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                    .testTag("settings_add_quick_tile_card"),
                shape = RoundedCornerShape(20.dp),
                tint = OrcaTokens.GlassFill,
                borderWidth = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isPersian) "افزودن کاشی به نوار سریع اندروید" else "Add Quick Settings Tile",
                            style = MaterialTheme.typography.titleMedium,
                            color = OrcaTokens.TextPrimary
                        )
                        Text(
                            text = if (isPersian) "اتصال و قطع فوری از پنل اعلان گوشی همراه با نمایش سرعت زنده"
                            else "Toggle VPN from system Quick Settings with live server & speed subtitle",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.CyanNeon
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        tint = OrcaTokens.CyanNeon
                    )
                }
            }
        }

        item {
            val settingsContext = LocalContext.current
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .clickable {
                        if (ShortcutManagerCompat.isRequestPinShortcutSupported(settingsContext)) {
                            val shortcutIntent = Intent(settingsContext, MainActivity::class.java).apply {
                                action = MainActivity.ACTION_QUICK_CONNECT
                                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                            }
                            val shortcut = ShortcutInfoCompat.Builder(settingsContext, "orca_pin_quick_connect")
                                .setShortLabel(settingsContext.getString(R.string.shortcut_quick_connect_short))
                                .setLongLabel(settingsContext.getString(R.string.shortcut_quick_connect_long))
                                .setIcon(IconCompat.createWithResource(settingsContext, R.drawable.orcanet_logo))
                                .setIntent(shortcutIntent)
                                .build()
                            val callbackIntent = ShortcutManagerCompat.createShortcutResultIntent(settingsContext, shortcut)
                            val successCallback = PendingIntent.getBroadcast(
                                settingsContext,
                                104,
                                callbackIntent,
                                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                            )
                            ShortcutManagerCompat.requestPinShortcut(
                                settingsContext,
                                shortcut,
                                successCallback.intentSender
                            )
                            Toast.makeText(
                                settingsContext,
                                if (isPersian) "پنجره افزودن میانبر صفحه اصلی باز شد" else "Pin shortcut dialog requested",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            Toast.makeText(
                                settingsContext,
                                if (isPersian) "لانچر گوشی از میانبر صفحه اصلی پشتیبانی نمی‌کند (آیکون برنامه را نگه دارید)"
                                else "Launcher does not support pinning; long-press app icon for shortcuts",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                    .testTag("settings_pin_shortcut_card"),
                shape = RoundedCornerShape(20.dp),
                tint = OrcaTokens.GlassFill,
                borderWidth = 1.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isPersian) "افزودن میانبر اتصال سریع به صفحه اصلی" else "Pin Quick-Connect Shortcut",
                            style = MaterialTheme.typography.titleMedium,
                            color = OrcaTokens.TextPrimary
                        )
                        Text(
                            text = if (isPersian) "قرار دادن آیکون اتصال یک‌ضرب اورکانت روی صفحه اصلی لانچر"
                            else "Pin a 1-tap connect shortcut directly to your home screen launcher",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.MintNeon
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                        tint = OrcaTokens.MintNeon
                    )
                }
            }
        }

        // Privacy & About
        item {
            SettingsCategoryHeader(stringResource(R.string.pref_category_about))
        }

        item {
            val uriHandler = LocalUriHandler.current
            val context = LocalContext.current
            val githubUrl = "https://github.com/AMIRTHRI"
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                tint = OrcaTokens.GlassFillElevated,
                borderBrush = OrcaTokens.GlassStrokeActive,
                borderWidth = 1.dp
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = OrcaTokens.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.pref_version),
                        style = MaterialTheme.typography.bodySmall,
                        color = OrcaTokens.CyanNeon
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.pref_privacy_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = OrcaTokens.MintNeon
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(OrcaTokens.CyanNeon.copy(alpha = 0.12f))
                            .clickable {
                                runCatching { uriHandler.openUri(githubUrl) }.onFailure {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(githubUrl)))
                                    }
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("settings_developer_github_link"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "PROGRAMMER : AMIR TAHERI",
                                style = MaterialTheme.typography.labelLarge,
                                color = OrcaTokens.TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = githubUrl,
                                style = MaterialTheme.typography.labelSmall,
                                color = OrcaTokens.CyanNeon
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Open GitHub",
                            tint = OrcaTokens.CyanNeon
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
fun SettingsCategoryHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = OrcaTokens.CyanNeon,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 10.dp)
    )
}

@Composable
fun SettingsToggleCard(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        tint = OrcaTokens.GlassFill,
        borderWidth = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = OrcaTokens.TextPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = OrcaTokens.TextSecondary
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = OrcaTokens.BgVoid,
                    checkedTrackColor = OrcaTokens.CyanNeon,
                    uncheckedThumbColor = OrcaTokens.TextTertiary,
                    uncheckedTrackColor = OrcaTokens.BgIndigo
                )
            )
        }
    }
}

@Composable
fun OrcaBottomBar(
    currentTab: AppTab,
    onTabSelected: (AppTab) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(30.dp),
            tint = OrcaTokens.GlassFillElevated,
            borderBrush = OrcaTokens.GlassStrokeActive,
            borderWidth = 1.dp,
            glowColor = OrcaTokens.CyanNeon.copy(alpha = 0.20f),
            glowElevation = 12.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp, horizontal = 6.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BottomNavItem(
                    tab = AppTab.Home,
                    icon = Icons.Filled.Security,
                    label = stringResource(R.string.nav_home),
                    selected = currentTab == AppTab.Home,
                    onClick = { onTabSelected(AppTab.Home) }
                )
                BottomNavItem(
                    tab = AppTab.Servers,
                    icon = Icons.Filled.Storage,
                    label = stringResource(R.string.nav_servers),
                    selected = currentTab == AppTab.Servers,
                    onClick = { onTabSelected(AppTab.Servers) }
                )
                BottomNavItem(
                    tab = AppTab.Routing,
                    icon = Icons.AutoMirrored.Filled.AltRoute,
                    label = stringResource(R.string.nav_routing),
                    selected = currentTab == AppTab.Routing,
                    onClick = { onTabSelected(AppTab.Routing) }
                )
                BottomNavItem(
                    tab = AppTab.Tools,
                    icon = Icons.Filled.Build,
                    label = stringResource(R.string.nav_tools),
                    selected = currentTab == AppTab.Tools,
                    onClick = { onTabSelected(AppTab.Tools) }
                )
                BottomNavItem(
                    tab = AppTab.Settings,
                    icon = Icons.Filled.Settings,
                    label = stringResource(R.string.nav_settings),
                    selected = currentTab == AppTab.Settings,
                    onClick = { onTabSelected(AppTab.Settings) }
                )
            }
        }
    }
}

@Composable
fun BottomNavItem(
    tab: AppTab,
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val animatedColor by animateColorAsState(
        targetValue = if (selected) OrcaTokens.CyanNeon else OrcaTokens.TextTertiary,
        animationSpec = tween(250),
        label = "nav_item_color"
    )
    val pillBg by animateColorAsState(
        targetValue = if (selected) OrcaTokens.CyanNeon.copy(alpha = 0.14f) else Color.Transparent,
        animationSpec = tween(250),
        label = "nav_pill_bg"
    )

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(pillBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = animatedColor,
            modifier = Modifier.size(21.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = animatedColor,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1
        )
    }
}
