package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.service.quicksettings.TileService
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.core.config.ConfigBuilder
import com.example.core.xray.XrayCoreBridge
import com.example.core.xray.XrayLogLevel
import com.example.data.local.OrcaDatabase
import com.example.data.preferences.OrcaAppSettings
import com.example.data.preferences.OrcaPreferences
import com.example.model.Profile
import com.example.model.ProtocolType
import com.example.service.xray.XrayServiceManager
import com.example.ui.components.ConnectionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class OrcaVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null
    private var statsJob: Job? = null
    private var connectJob: Job? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val tunnelMutex = Mutex()
    private val sessionGeneration = AtomicLong(0L)
    private val stoppedDueToError = AtomicBoolean(false)

    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile
    private var lastPhysicalNetwork: Network? = null
    private var currentServerName: String = "Orca Server"
    private var startTimeMs: Long = 0L
    private val lastRecordedSessionUp = AtomicLong(0L)
    private val lastRecordedSessionDown = AtomicLong(0L)
    private val pendingFlushUp = AtomicLong(0L)
    private val pendingFlushDown = AtomicLong(0L)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        registerNetworkCallback()
        serviceScope.launch {
            XrayCoreBridge.initEnvironment(applicationContext)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: ACTION_START
        when (action) {
            ACTION_START -> {
                val serverName = intent?.getStringExtra("profile_name") ?: "Orca Server"
                val profileId = intent?.getStringExtra("profile_id")
                currentServerName = serverName
                promoteToForeground(serverName, "Establishing encrypted tunnel…")
                startVpnTunnel(profileId)
            }
            ACTION_STOP -> {
                stopVpnTunnel(userInitiated = true)
            }
        }
        return START_NOT_STICKY
    }

    private fun promoteToForeground(title: String, content: String) {
        val notification = buildNotification(title, content)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startVpnTunnel(intentProfileId: String?) {
        val myGeneration = sessionGeneration.incrementAndGet()
        stoppedDueToError.set(false)
        connectJob?.cancel()
        connectJob = serviceScope.launch {
            tunnelMutex.withLock {
                if (sessionGeneration.get() != myGeneration) return@withLock

                try {
                    // Tear down any pre-existing core loop or TUN fd before creating a new tunnel
                    teardownCoreAndTun()

                    startTimeMs = System.currentTimeMillis()

                    // 1. Load User Preferences
                    val appSettings = try {
                        OrcaPreferences(applicationContext).settingsFlow.first()
                    } catch (_: Exception) {
                        OrcaAppSettings()
                    }

                    // 2. Resolve Active Profile (intent -> VpnController -> saved pref -> first DB item)
                    val db = OrcaDatabase.getInstance(applicationContext)
                    val activeProfile: Profile? =
                        intentProfileId?.let { id -> db.profileDao().getProfileById(id)?.toDomain() }
                            ?: VpnController.activeProfile.value
                            ?: appSettings.activeProfileId?.let { id -> db.profileDao().getProfileById(id)?.toDomain() }
                            ?: db.profileDao().getAllProfiles().firstOrNull()?.toDomain()

                    if (activeProfile == null) {
                        failConnection("No proxy profile configured. Import or select a server first.")
                        return@withLock
                    }

                    // 3. Validate Profile Parameters
                    val validation = XrayServiceManager.validateProfile(activeProfile)
                    if (validation.isFailure) {
                        val reason = validation.exceptionOrNull()?.message ?: "Invalid server profile"
                        failConnection(reason)
                        return@withLock
                    }

                    currentServerName = activeProfile.name
                    VpnController.updateActiveServer(activeProfile.name)

                    val relayProfile = if (appSettings.isMultiHopEnabled && !appSettings.relayProfileId.isNullOrBlank()) {
                        try {
                            db.profileDao().getProfileById(appSettings.relayProfileId)?.toDomain()
                        } catch (_: Exception) {
                            null
                        }
                    } else {
                        null
                    }

                    // 4. Pre-resolve Server Domains via underlying physical NOT_VPN network DNS BEFORE TUN hijacks routing
                    val underlyingNet = resolveBestPhysicalNetwork()
                    val preResolvedHosts = ConfigBuilder.resolveServerHosts(
                        activeProfile.serverAddress,
                        relayProfile?.serverAddress,
                        network = underlyingNet
                    )
                    if (!ConfigBuilder.isIpLiteral(activeProfile.serverAddress) &&
                        !preResolvedHosts.containsKey(activeProfile.serverAddress.trim())
                    ) {
                        XrayServiceManager.log(
                            "Could not pre-resolve ${activeProfile.serverAddress}; using direct bootstrap DNS inside core",
                            XrayLogLevel.WARNING
                        )
                    }

                    if (sessionGeneration.get() != myGeneration) return@withLock

                    // 5. Configure Android VpnService TUN Builder (IPv4 + IPv6 to eliminate IPv6 bypass/stalls)
                    val tunMtu = if (activeProfile.protocol == ProtocolType.WIREGUARD) {
                        activeProfile.mtu.coerceIn(1200, 1500)
                    } else {
                        1500
                    }
                    val primaryDns = appSettings.dnsPrimaryIp.ifBlank { "1.1.1.1" }
                    val builder = Builder()
                        .setSession("OrcaNet - ${activeProfile.name}")
                        .setMtu(tunMtu)
                        .addAddress("172.19.0.1", 30)
                        .addRoute("0.0.0.0", 0)
                        .addAddress("fd00:10:10:2::1", 126)
                        .addRoute("::", 0)
                        .addDnsServer(primaryDns)

                    if (primaryDns != "8.8.8.8") {
                        builder.addDnsServer("8.8.8.8")
                    }

                    // CRITICAL: Exclude OrcaNet itself from VPN routing so Xray's outbound connections never loop
                    try {
                        builder.addDisallowedApplication(packageName)
                    } catch (e: PackageManager.NameNotFoundException) {
                        Log.w(TAG, "Self package not found for disallowed application: ${e.message}")
                    }

                    // Apply Per-App Split Tunneling bypass rules
                    for (bypassPkg in appSettings.bypassedPackages) {
                        if (bypassPkg.isBlank() || bypassPkg == packageName) continue
                        try {
                            builder.addDisallowedApplication(bypassPkg)
                        } catch (_: PackageManager.NameNotFoundException) {
                            // App no longer installed
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        builder.setMetered(false)
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        val activeNet = underlyingNet ?: resolveBestPhysicalNetwork()
                        if (activeNet != null) {
                            try {
                                setUnderlyingNetworks(arrayOf(activeNet))
                            } catch (e: Exception) {
                                Log.w(TAG, "setUnderlyingNetworks initial warning: ${e.message}")
                            }
                        }
                    }

                    val established = builder.establish()
                    if (established == null) {
                        failConnection("Failed to create Android VPN TUN interface (permission missing or revoked by another VPN)")
                        return@withLock
                    }
                    vpnInterface = established

                    XrayCoreBridge.registerJavaSocketProtector { socket ->
                        try {
                            protect(socket)
                        } catch (e: Exception) {
                            Log.w(TAG, "Failed to protect Java socket: ${e.message}")
                            false
                        }
                    }

                    // 6. Start Xray-core v26.11.9 directly on established.fd
                    val startResult = XrayServiceManager.startProxy(
                        context = this@OrcaVpnService,
                        profile = activeProfile,
                        settings = appSettings,
                        relayProfile = relayProfile,
                        tunFd = established.fd,
                        socketProtector = { socketFd ->
                            try {
                                protect(socketFd)
                            } catch (e: Exception) {
                                Log.w(TAG, "Failed to protect socket $socketFd: ${e.message}")
                                false
                            }
                        },
                        preResolvedHosts = preResolvedHosts
                    )

                    if (sessionGeneration.get() != myGeneration) {
                        teardownCoreAndTun()
                        return@withLock
                    }

                    if (startResult.isFailure || !XrayCoreBridge.isRunning()) {
                        val reason = startResult.exceptionOrNull()?.message
                            ?: "Xray-core failed to start loop on TUN fd=${established.fd}"
                        teardownCoreAndTun()
                        failConnection(reason)
                        return@withLock
                    }

                    // 7. Update Notification & UI State
                    lastRecordedSessionUp.set(0L)
                    lastRecordedSessionDown.set(0L)
                    pendingFlushUp.set(0L)
                    pendingFlushDown.set(0L)
                    notifySafe(buildNotification(activeProfile.name, "Protected • 0 B/s"))
                    VpnController.updateError(null)
                    VpnController.updateStatus(ConnectionStatus.Connected)
                    VpnController.updateActiveServer(activeProfile.name)
                    requestTileRefresh()

                    startStatsTicker(myGeneration)
                    XrayServiceManager.log(
                        "TUN interface active (fd=${established.fd}, MTU=$tunMtu) routed through Xray v26.11.9 -> ${activeProfile.name} (${activeProfile.serverAddress}:${activeProfile.serverPort})"
                    )
                } catch (e: Exception) {
                    if (sessionGeneration.get() != myGeneration) return@withLock
                    Log.e(TAG, "Error establishing VPN: ${e.message}", e)
                    teardownCoreAndTun()
                    failConnection(e.localizedMessage ?: "Unexpected error establishing VPN tunnel")
                }
            }
        }
    }

    private fun failConnection(reason: String) {
        Log.e(TAG, "VPN connection failed: $reason")
        XrayServiceManager.log("VPN failed: $reason", XrayLogLevel.ERROR)
        stoppedDueToError.set(true)
        statsJob?.cancel()
        statsJob = null
        VpnController.updateSpeeds("0 KB/s", "0 KB/s")
        VpnController.updateDuration(0L)
        VpnController.updateError(reason)
        VpnController.updateStatus(ConnectionStatus.Error)
        requestTileRefresh()
        try {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {}
        stopSelf()
    }

    private fun startStatsTicker(generation: Long) {
        statsJob?.cancel()
        statsJob = serviceScope.launch {
            var ticksSinceFlush = 0
            while (isActive && sessionGeneration.get() == generation) {
                delay(1000)
                if (sessionGeneration.get() != generation) break
                if (!XrayCoreBridge.isRunning()) {
                    // Native core exited unexpectedly
                    flushTrafficUsageToPreferences(captureLiveStats = true)
                    val coreErr = XrayCoreBridge.getLastCoreError()?.takeIf { it.isNotBlank() }
                    val detail = if (coreErr != null) {
                        "Xray-core stopped unexpectedly: $coreErr"
                    } else {
                        "Xray-core process stopped unexpectedly"
                    }
                    failConnection(detail)
                    teardownCoreAndTun()
                    break
                }
                val stats = XrayServiceManager.trafficStats.value
                val stepUp = (stats.uplinkBytes - lastRecordedSessionUp.get()).coerceAtLeast(0L)
                val stepDown = (stats.downlinkBytes - lastRecordedSessionDown.get()).coerceAtLeast(0L)
                if (stepUp > 0L) {
                    lastRecordedSessionUp.set(stats.uplinkBytes)
                    pendingFlushUp.addAndGet(stepUp)
                }
                if (stepDown > 0L) {
                    lastRecordedSessionDown.set(stats.downlinkBytes)
                    pendingFlushDown.addAndGet(stepDown)
                }
                ticksSinceFlush++
                val totalPending = pendingFlushUp.get() + pendingFlushDown.get()
                if (ticksSinceFlush >= 5 || totalPending >= 16_384L) {
                    flushTrafficUsageToPreferences(captureLiveStats = false)
                    ticksSinceFlush = 0
                }

                val upStr = stats.formattedUpSpeed
                val downStr = stats.formattedDownSpeed
                val elapsedSec = (System.currentTimeMillis() - startTimeMs) / 1000

                VpnController.updateSpeeds(upStr, downStr)
                VpnController.updateDuration(elapsedSec)

                notifySafe(
                    buildNotification(
                        currentServerName,
                        "↓ $downStr  ↑ $upStr • ${formatDuration(elapsedSec)}"
                    )
                )
            }
        }
    }

    private suspend fun flushTrafficUsageToPreferences(captureLiveStats: Boolean) {
        if (captureLiveStats) {
            val stats = XrayServiceManager.trafficStats.value
            val remUp = (stats.uplinkBytes - lastRecordedSessionUp.get()).coerceAtLeast(0L)
            val remDown = (stats.downlinkBytes - lastRecordedSessionDown.get()).coerceAtLeast(0L)
            if (remUp > 0L) {
                lastRecordedSessionUp.set(stats.uplinkBytes)
                pendingFlushUp.addAndGet(remUp)
            }
            if (remDown > 0L) {
                lastRecordedSessionDown.set(stats.downlinkBytes)
                pendingFlushDown.addAndGet(remDown)
            }
        }
        val flushUp = pendingFlushUp.getAndSet(0L)
        val flushDown = pendingFlushDown.getAndSet(0L)
        if (flushUp > 0L || flushDown > 0L) {
            runCatching {
                OrcaPreferences(applicationContext).recordTrafficDelta(flushUp, flushDown)
            }
        }
    }

    private fun requestTileRefresh() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching {
                TileService.requestListeningState(
                    this,
                    ComponentName(this, OrcaTileService::class.java)
                )
            }
        }
    }

    private fun stopVpnTunnel(userInitiated: Boolean = true) {
        val stopGen = sessionGeneration.incrementAndGet()
        connectJob?.cancel()
        connectJob = null
        statsJob?.cancel()
        statsJob = null

        serviceScope.launch {
            tunnelMutex.withLock {
                if (sessionGeneration.get() != stopGen) return@withLock
                teardownCoreAndTun()
                if (!stoppedDueToError.get() || userInitiated) {
                    VpnController.updateSpeeds("0 KB/s", "0 KB/s")
                    VpnController.updateDuration(0L)
                    VpnController.updateError(null)
                    VpnController.updateStatus(ConnectionStatus.Disconnected)
                    requestTileRefresh()
                    XrayServiceManager.log("VPN Tunnel stopped")
                }
                try {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } catch (_: Exception) {}
                stopSelf()
            }
        }
    }

    private suspend fun teardownCoreAndTun() {
        try {
            statsJob?.cancel()
            statsJob = null
            flushTrafficUsageToPreferences(captureLiveStats = true)

            if (XrayCoreBridge.isRunning()) {
                XrayServiceManager.stopProxy()
                delay(60)
            }

            lastRecordedSessionUp.set(0L)
            lastRecordedSessionDown.set(0L)

            XrayCoreBridge.clearSocketProtectors()

            try {
                vpnInterface?.close()
            } catch (_: Exception) {}
            vpnInterface = null
        } catch (e: Exception) {
            Log.e(TAG, "Error tearing down core/TUN: ${e.message}", e)
        }
    }

    private fun notifySafe(notification: Notification) {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission absent: ${e.message}")
        } catch (_: Exception) {}
    }

    override fun onRevoke() {
        super.onRevoke()
        stopVpnTunnel(userInitiated = true)
    }

    private fun buildNotification(title: String, content: String): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val disconnectIntent = Intent(this, OrcaVpnService::class.java).apply {
            action = ACTION_STOP
        }
        val disconnectPending = PendingIntent.getService(
            this,
            1,
            disconnectIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("OrcaNet • $title")
            .setContentText(content)
            .setSmallIcon(R.drawable.orca_icon_1792753208031)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .addAction(R.drawable.orca_icon_1792753208031, "Disconnect", disconnectPending)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Orca VPN Tunnel",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows live connection state, throughput and quick actions"
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun resolveBestPhysicalNetwork(): Network? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null
        val cm = connectivityManager ?: (getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager)
            ?.also { connectivityManager = it } ?: return lastPhysicalNetwork

        lastPhysicalNetwork?.let { cached ->
            val caps = runCatching { cm.getNetworkCapabilities(cached) }.getOrNull()
            if (caps != null &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            ) {
                XrayCoreBridge.updateUnderlyingNetwork(cached)
                return cached
            }
        }

        val active = cm.activeNetwork
        if (active != null) {
            val activeCaps = runCatching { cm.getNetworkCapabilities(active) }.getOrNull()
            if (activeCaps != null &&
                activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            ) {
                lastPhysicalNetwork = active
                XrayCoreBridge.updateUnderlyingNetwork(active)
                return active
            }
        }

        val nonVpn = runCatching {
            cm.allNetworks.firstOrNull { net ->
                val caps = cm.getNetworkCapabilities(net)
                caps != null &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            }
        }.getOrNull()
        if (nonVpn != null) {
            lastPhysicalNetwork = nonVpn
            XrayCoreBridge.updateUnderlyingNetwork(nonVpn)
        }
        return nonVpn
    }

    private fun registerNetworkCallback() {
        try {
            connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            resolveBestPhysicalNetwork()
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()

            networkCallback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    lastPhysicalNetwork = network
                    XrayCoreBridge.updateUnderlyingNetwork(network)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && vpnInterface != null) {
                        try {
                            setUnderlyingNetworks(arrayOf(network))
                        } catch (_: Exception) {}
                    }
                    if (VpnController.status.value == ConnectionStatus.Connected) {
                        serviceScope.launch {
                            XrayServiceManager.log("Underlying network changed. Updated VPN underlying network route.")
                        }
                    }
                }

                override fun onLost(network: Network) {
                    if (lastPhysicalNetwork == network) {
                        lastPhysicalNetwork = null
                        XrayCoreBridge.updateUnderlyingNetwork(resolveBestPhysicalNetwork())
                    }
                    if (VpnController.status.value == ConnectionStatus.Connected) {
                        serviceScope.launch {
                            XrayServiceManager.log("Underlying network connection lost. Standby for auto-reconnect.")
                        }
                    }
                }
            }
            connectivityManager?.registerNetworkCallback(request, networkCallback!!)
        } catch (e: Exception) {
            Log.w(TAG, "Could not register network callback: ${e.message}")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        networkCallback?.let {
            try {
                connectivityManager?.unregisterNetworkCallback(it)
            } catch (_: Exception) {}
        }
        // Preserve ConnectionStatus.Error if service was stopped because startup failed!
        if (!stoppedDueToError.get() && VpnController.status.value != ConnectionStatus.Error) {
            stopVpnTunnel(userInitiated = false)
        } else {
            connectJob?.cancel()
            statsJob?.cancel()
            serviceScope.launch {
                tunnelMutex.withLock {
                    teardownCoreAndTun()
                }
            }
        }
    }

    private fun formatDuration(seconds: Long): String {
        val m = seconds / 60
        val s = seconds % 60
        return String.format(java.util.Locale.US, "%02d:%02d", m, s)
    }

    companion object {
        private const val TAG = "OrcaVpnService"
        const val CHANNEL_ID = "orca_vpn_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_START = "app.orca.client.START_VPN"
        const val ACTION_STOP = "app.orca.client.STOP_VPN"
    }
}
