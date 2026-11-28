package com.example.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.xray.XrayDelayResult
import com.example.core.xray.XrayLogLevel
import com.example.core.xray.XrayState
import com.example.model.Profile
import com.example.service.VpnController
import com.example.service.xray.XrayServiceManager
import com.example.ui.components.ConnectionStatus
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * UI state representing the proxy connection status, latency, health score,
 * smart auto-failover telemetry, and throughput metrics.
 */
data class ProxyConnectionUiState(
    val connectionStatus: ConnectionStatus = ConnectionStatus.Disconnected,
    val xrayState: XrayState = XrayState.STOPPED,
    val latencyMs: Long? = null,
    val isTestingLatency: Boolean = false,
    val latencyError: String? = null,
    val activeServerName: String? = null,
    val activeProfile: Profile? = null,
    val uplinkSpeed: String = "0 KB/s",
    val downlinkSpeed: String = "0 KB/s",
    val sessionDurationSeconds: Long = 0L,
    val formattedDuration: String = "00:00",
    val totalUpload: String = "0 B",
    val totalDownload: String = "0 B",
    val isPeriodicLatencyCheckEnabled: Boolean = true,
    val errorMessage: String? = null,
    val connectionHealthScore: Int = 100,
    val isAutoFailoverEnabled: Boolean = true,
    val failoverCount: Int = 0,
    val lastFailoverServer: String? = null,
    val isFailoverInProgress: Boolean = false,
    val downSpeedHistoryBps: List<Float> = emptyList(),
    val upSpeedHistoryBps: List<Float> = emptyList(),
    val diagnosticHint: String? = null
) {
    val isConnected: Boolean
        get() = connectionStatus == ConnectionStatus.Connected

    val isConnecting: Boolean
        get() = connectionStatus == ConnectionStatus.Connecting || connectionStatus == ConnectionStatus.Reconnecting

    val formattedLatency: String
        get() = when {
            isTestingLatency -> "…"
            latencyMs != null && latencyMs >= 0 -> "${latencyMs} ms"
            else -> "--"
        }
}

/**
 * ViewModel that manages the proxy connection state, exposing StateFlows to UI components
 * to track current connectivity status, latency, health score, auto-failover, and session stats.
 */
class ProxyConnectionViewModel(
    private val vpnController: VpnController = VpnController,
    private val xrayService: XrayServiceManager = XrayServiceManager,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModel() {

    // Internal latency & error state
    private val _latencyMs = MutableStateFlow<Long?>(null)
    val latencyMs: StateFlow<Long?> = _latencyMs.asStateFlow()

    private val _isTestingLatency = MutableStateFlow(false)
    val isTestingLatency: StateFlow<Boolean> = _isTestingLatency.asStateFlow()

    private val _latencyError = MutableStateFlow<String?>(null)
    val latencyError: StateFlow<String?> = _latencyError.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _isPeriodicLatencyCheckEnabled = MutableStateFlow(true)
    val isPeriodicLatencyCheckEnabled: StateFlow<Boolean> = _isPeriodicLatencyCheckEnabled.asStateFlow()

    // Auto-failover & health state
    private val _connectionHealthScore = MutableStateFlow(100)
    val connectionHealthScore: StateFlow<Int> = _connectionHealthScore.asStateFlow()

    private val _isAutoFailoverEnabled = MutableStateFlow(true)
    val isAutoFailoverEnabled: StateFlow<Boolean> = _isAutoFailoverEnabled.asStateFlow()

    private val _failoverThresholdMs = MutableStateFlow(2500)
    private val _failoverCount = MutableStateFlow(0)
    private val _lastFailoverServer = MutableStateFlow<String?>(null)
    private val _isFailoverInProgress = MutableStateFlow(false)
    private val _candidateProfiles = MutableStateFlow<List<Profile>>(emptyList())
    private val _appSettings = MutableStateFlow(com.example.data.preferences.OrcaAppSettings())
    private val _relayProfile = MutableStateFlow<Profile?>(null)

    // Granular connectivity flow
    val connectivityStatus: StateFlow<ConnectionStatus> = vpnController.status

    private val _diagnosticHint = MutableStateFlow<String?>(null)
    val diagnosticHint: StateFlow<String?> = _diagnosticHint.asStateFlow()

    private var periodicLatencyJob: Job? = null
    private var consecutiveFailures: Int = 0
    private var lastAutoFailoverAtMs: Long = 0L
    private var failoverCallback: ((Profile) -> Unit)? = null

    private data class ConnectionCoreState(
        val status: ConnectionStatus,
        val xrayState: XrayState,
        val profile: Profile?,
        val latency: Long?,
        val isTesting: Boolean
    )

    private data class TrafficMetricState(
        val upSpeed: String,
        val downSpeed: String,
        val duration: Long,
        val uploadFormatted: String,
        val downloadFormatted: String
    )

    private data class FailoverState(
        val healthScore: Int,
        val autoFailoverEnabled: Boolean,
        val failoverCount: Int,
        val lastFailoverServer: String?,
        val isFailoverInProgress: Boolean
    )

    private data class ErrorAndMonitorState(
        val serverName: String?,
        val latencyError: String?,
        val errorMessage: String?,
        val periodicCheckEnabled: Boolean
    )

    private val coreStateFlow = combine(
        vpnController.status,
        xrayService.state,
        vpnController.activeProfile,
        _latencyMs,
        _isTestingLatency
    ) { status, xrayState, profile, latency, isTesting ->
        ConnectionCoreState(status, xrayState, profile, latency, isTesting)
    }

    private val trafficMetricFlow = combine(
        vpnController.uplinkSpeed,
        vpnController.downlinkSpeed,
        vpnController.sessionDurationSeconds,
        xrayService.trafficStats
    ) { upSpeed, downSpeed, duration, stats ->
        TrafficMetricState(
            upSpeed = upSpeed,
            downSpeed = downSpeed,
            duration = duration,
            uploadFormatted = stats.formattedTotalUpload,
            downloadFormatted = stats.formattedTotalDownload
        )
    }

    private val failoverStateFlow = combine(
        _connectionHealthScore,
        _isAutoFailoverEnabled,
        _failoverCount,
        _lastFailoverServer,
        _isFailoverInProgress
    ) { health, enabled, count, lastServer, inProgress ->
        FailoverState(health, enabled, count, lastServer, inProgress)
    }

    private val errorAndMonitorFlow = combine(
        vpnController.activeServerName,
        _latencyError,
        _errorMessage,
        vpnController.errorMessage,
        _isPeriodicLatencyCheckEnabled
    ) { serverName, latErr, vmErr, vpnErr, periodicEnabled ->
        ErrorAndMonitorState(serverName, latErr, vpnErr ?: vmErr, periodicEnabled)
    }

    private val speedHistoryFlow = combine(
        vpnController.downSpeedHistoryBps,
        vpnController.upSpeedHistoryBps,
        _diagnosticHint
    ) { downHistory, upHistory, hint ->
        Triple(downHistory, upHistory, hint)
    }

    /**
     * Unified UI state stream combining connectivity status, underlying Xray engine state,
     * latency benchmarks, smart failover health metrics, and live traffic throughput.
     */
    val uiState: StateFlow<ProxyConnectionUiState> = combine(
        coreStateFlow,
        trafficMetricFlow,
        failoverStateFlow,
        errorAndMonitorFlow,
        speedHistoryFlow
    ) { core, traffic, failover, errMon, speedAndHint ->
        ProxyConnectionUiState(
            connectionStatus = core.status,
            xrayState = core.xrayState,
            latencyMs = core.latency,
            isTestingLatency = core.isTesting,
            latencyError = errMon.latencyError,
            activeServerName = errMon.serverName ?: core.profile?.name,
            activeProfile = core.profile,
            uplinkSpeed = traffic.upSpeed,
            downlinkSpeed = traffic.downSpeed,
            sessionDurationSeconds = traffic.duration,
            formattedDuration = formatDuration(traffic.duration),
            totalUpload = traffic.uploadFormatted,
            totalDownload = traffic.downloadFormatted,
            isPeriodicLatencyCheckEnabled = errMon.periodicCheckEnabled,
            errorMessage = errMon.errorMessage,
            connectionHealthScore = failover.healthScore,
            isAutoFailoverEnabled = failover.autoFailoverEnabled,
            failoverCount = failover.failoverCount,
            lastFailoverServer = failover.lastFailoverServer,
            isFailoverInProgress = failover.isFailoverInProgress,
            downSpeedHistoryBps = speedAndHint.first,
            upSpeedHistoryBps = speedAndHint.second,
            diagnosticHint = speedAndHint.third
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ProxyConnectionUiState()
    )

    init {
        viewModelScope.launch {
            vpnController.status.collect { status ->
                when (status) {
                    ConnectionStatus.Connected -> {
                        consecutiveFailures = 0
                        _connectionHealthScore.value = 100
                        measureLatency()
                        startPeriodicLatencyMonitoring()
                    }
                    ConnectionStatus.Disconnected, ConnectionStatus.Error -> {
                        stopPeriodicLatencyMonitoring()
                        consecutiveFailures = 0
                        _isFailoverInProgress.value = false
                        if (status == ConnectionStatus.Disconnected) {
                            _latencyMs.value = null
                            _latencyError.value = null
                            _diagnosticHint.value = null
                            _connectionHealthScore.value = 100
                        } else {
                            _connectionHealthScore.value = 20
                        }
                    }
                    else -> {}
                }
            }
        }
    }

    fun updateCandidateProfiles(profiles: List<Profile>) {
        _candidateProfiles.value = profiles
    }

    fun updateConnectionSettings(
        settings: com.example.data.preferences.OrcaAppSettings,
        relayProfile: Profile? = null
    ) {
        _appSettings.value = settings
        _relayProfile.value = relayProfile
    }

    fun setAutoFailoverEnabled(enabled: Boolean) {
        _isAutoFailoverEnabled.value = enabled
    }

    fun setFailoverThresholdMs(thresholdMs: Int) {
        _failoverThresholdMs.value = thresholdMs.coerceIn(500, 10_000)
    }

    fun registerFailoverCallback(callback: (Profile) -> Unit) {
        failoverCallback = callback
    }

    /**
     * Initiates connection to the specified proxy profile.
     */
    fun connect(context: Context, profile: Profile) {
        _errorMessage.value = null
        _latencyError.value = null
        _diagnosticHint.value = null
        consecutiveFailures = 0
        vpnController.startVpn(context, profile)
    }

    /**
     * Disconnects the active proxy tunnel.
     */
    fun disconnect(context: Context) {
        vpnController.stopVpn(context)
        _latencyMs.value = null
        _latencyError.value = null
        _diagnosticHint.value = null
        consecutiveFailures = 0
        _connectionHealthScore.value = 100
        _isFailoverInProgress.value = false
    }

    /**
     * Toggles between connecting and disconnecting for the current or selected profile.
     */
    fun toggleConnection(context: Context, targetProfile: Profile?) {
        val current = vpnController.status.value
        if (current == ConnectionStatus.Connected || current == ConnectionStatus.Connecting || current == ConnectionStatus.Reconnecting) {
            disconnect(context)
        } else if (targetProfile != null) {
            connect(context, targetProfile)
        } else {
            _errorMessage.value = "No proxy profile selected"
        }
    }

    /**
     * Measures the latency (ping / round-trip time) to the proxy server node.
     * Tracks consecutive health failures and triggers Smart Auto-Failover if enabled.
     */
    fun measureLatency(targetProfile: Profile? = null, timeoutMs: Int = 3000): Job {
        val profileToTest = targetProfile ?: vpnController.activeProfile.value
        if (profileToTest == null) {
            _latencyError.value = "No server profile available for latency test"
            return Job().apply { complete() }
        }

        val isTestingActiveNode = targetProfile == null || targetProfile.id == vpnController.activeProfile.value?.id

        return viewModelScope.launch(ioDispatcher) {
            _isTestingLatency.value = true
            _latencyError.value = null
            try {
                val result: XrayDelayResult = xrayService.measureNodeLatency(
                    profile = profileToTest,
                    settings = _appSettings.value,
                    timeoutMs = timeoutMs,
                    dispatcher = ioDispatcher,
                    relayProfile = if (isTestingActiveNode) _relayProfile.value else null
                )
                if (result.isSuccess) {
                    _latencyMs.value = result.delayMs
                    _latencyError.value = null
                    _diagnosticHint.value = result.diagnosticHint

                    if (isTestingActiveNode) {
                        val threshold = _failoverThresholdMs.value.toLong()
                        if (result.delayMs <= threshold) {
                            consecutiveFailures = 0
                            _connectionHealthScore.value = calculateHealthScore(result.delayMs, 0)
                        } else {
                            consecutiveFailures++
                            _connectionHealthScore.value = calculateHealthScore(result.delayMs, consecutiveFailures)
                            maybeTriggerAutoFailover()
                        }
                    }
                } else {
                    _latencyMs.value = -1L
                    _latencyError.value = result.errorMessage ?: "Latency test timed out"
                    _diagnosticHint.value = result.diagnosticHint

                    if (isTestingActiveNode) {
                        consecutiveFailures++
                        _connectionHealthScore.value = calculateHealthScore(-1L, consecutiveFailures)
                        maybeTriggerAutoFailover()
                    }
                }
            } catch (e: Exception) {
                _latencyMs.value = -1L
                _latencyError.value = e.localizedMessage ?: "Failed to measure latency"
                _diagnosticHint.value = null
                if (isTestingActiveNode) {
                    consecutiveFailures++
                    _connectionHealthScore.value = calculateHealthScore(-1L, consecutiveFailures)
                    maybeTriggerAutoFailover()
                }
            } finally {
                _isTestingLatency.value = false
            }
        }
    }

    /**
     * Manually triggers an immediate Smart Failover probe to switch to the fastest standby server.
     */
    fun forceFailoverNow(): Job {
        return viewModelScope.launch(ioDispatcher) {
            performAutoFailover()
        }
    }

    internal suspend fun maybeTriggerAutoFailover(nowMs: Long = System.currentTimeMillis()) {
        if (vpnController.status.value == ConnectionStatus.Connected &&
            _isAutoFailoverEnabled.value &&
            consecutiveFailures >= AUTO_FAILOVER_FAILURE_THRESHOLD &&
            !_isFailoverInProgress.value &&
            (nowMs - lastAutoFailoverAtMs) >= FAILOVER_COOLDOWN_MS
        ) {
            lastAutoFailoverAtMs = nowMs
            performAutoFailover()
        }
    }

    private suspend fun performAutoFailover() {
        val currentActive = vpnController.activeProfile.value
        val candidates = _candidateProfiles.value.filter { it.id != currentActive?.id }
        if (candidates.isEmpty()) {
            xrayService.log("Auto-Failover skipped: no standby servers available", XrayLogLevel.WARNING)
            return
        }

        _isFailoverInProgress.value = true
        xrayService.log(
            "Smart Auto-Failover scanning ${candidates.size} standby node(s)…",
            XrayLogLevel.WARNING
        )

        try {
            val tested = coroutineScope {
                candidates.take(12).map { candidate ->
                    async(ioDispatcher) {
                        val res = xrayService.measureNodeLatency(
                            profile = candidate,
                            settings = _appSettings.value,
                            timeoutMs = 2000,
                            dispatcher = ioDispatcher,
                            relayProfile = _relayProfile.value
                        )
                        candidate to res
                    }
                }.awaitAll()
            }

            val bestPair = tested
                .filter { (_, res) -> res.isSuccess && res.delayMs > 0 }
                .minByOrNull { (_, res) -> res.delayMs }

            if (bestPair != null) {
                val (bestProfile, bestResult) = bestPair
                consecutiveFailures = 0
                _failoverCount.value = _failoverCount.value + 1
                _lastFailoverServer.value = bestProfile.name
                _latencyMs.value = bestResult.delayMs
                _connectionHealthScore.value = calculateHealthScore(bestResult.delayMs, 0)

                xrayService.log(
                    "Smart Auto-Failover switching to ${bestProfile.name} (${bestResult.delayMs} ms)",
                    XrayLogLevel.INFO
                )
                failoverCallback?.invoke(bestProfile)
            } else {
                xrayService.log(
                    "Smart Auto-Failover found no reachable standby servers",
                    XrayLogLevel.ERROR
                )
                _errorMessage.value = "Auto-failover: No reachable standby servers"
            }
        } finally {
            _isFailoverInProgress.value = false
        }
    }

    private fun calculateHealthScore(latencyMs: Long?, consecutiveFails: Int): Int {
        if (latencyMs == null) return 100
        if (latencyMs < 0) return (70 - consecutiveFails * 30).coerceIn(10, 60)
        val baseScore = when {
            latencyMs < 120 -> 98
            latencyMs < 250 -> 90
            latencyMs < 600 -> 76
            latencyMs < _failoverThresholdMs.value -> 58
            else -> 36
        }
        return (baseScore - consecutiveFails * 15).coerceIn(10, 100)
    }

    /**
     * Starts periodic background latency checks while the tunnel remains active.
     */
    fun startPeriodicLatencyMonitoring(intervalMs: Long = 15000L) {
        if (!_isPeriodicLatencyCheckEnabled.value) return
        periodicLatencyJob?.cancel()
        periodicLatencyJob = viewModelScope.launch {
            while (isActive && vpnController.status.value == ConnectionStatus.Connected) {
                delay(intervalMs)
                if (vpnController.status.value == ConnectionStatus.Connected) {
                    measureLatency(timeoutMs = 3000)
                }
            }
        }
    }

    /**
     * Stops periodic background latency checks.
     */
    fun stopPeriodicLatencyMonitoring() {
        periodicLatencyJob?.cancel()
        periodicLatencyJob = null
    }

    /**
     * Toggles automatic periodic latency checking on or off.
     */
    fun setPeriodicLatencyCheckEnabled(enabled: Boolean) {
        _isPeriodicLatencyCheckEnabled.value = enabled
        if (enabled && vpnController.status.value == ConnectionStatus.Connected) {
            startPeriodicLatencyMonitoring()
        } else if (!enabled) {
            stopPeriodicLatencyMonitoring()
        }
    }

    /**
     * Clears any displayed error message.
     */
    fun clearError() {
        _errorMessage.value = null
        _latencyError.value = null
        _diagnosticHint.value = null
        vpnController.updateError(null)
        if (vpnController.status.value == ConnectionStatus.Error) {
            vpnController.updateStatus(ConnectionStatus.Disconnected)
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopPeriodicLatencyMonitoring()
    }

    private fun formatDuration(seconds: Long): String {
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val secs = seconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, secs)
        }
    }

    companion object {
        const val AUTO_FAILOVER_FAILURE_THRESHOLD = 3
        const val FAILOVER_COOLDOWN_MS = 60_000L

        val Factory: ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                if (modelClass.isAssignableFrom(ProxyConnectionViewModel::class.java)) {
                    return ProxyConnectionViewModel() as T
                }
                throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
            }
        }
    }
}
