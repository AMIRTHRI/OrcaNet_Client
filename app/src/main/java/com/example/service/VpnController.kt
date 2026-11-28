package com.example.service

import android.content.Context
import android.content.Intent
import com.example.core.xray.XrayDelayResult
import com.example.model.Profile
import com.example.service.xray.XrayServiceManager
import com.example.ui.components.ConnectionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

object VpnController {

    private val scope = CoroutineScope(Dispatchers.Main)

    private val _status = MutableStateFlow(ConnectionStatus.Disconnected)
    val status: StateFlow<ConnectionStatus> = _status.asStateFlow()

    private val _activeServerName = MutableStateFlow<String?>(null)
    val activeServerName: StateFlow<String?> = _activeServerName.asStateFlow()

    private val _activeProfile = MutableStateFlow<Profile?>(null)
    val activeProfile: StateFlow<Profile?> = _activeProfile.asStateFlow()

    private val _uplinkSpeed = MutableStateFlow("0 KB/s")
    val uplinkSpeed: StateFlow<String> = _uplinkSpeed.asStateFlow()

    private val _downlinkSpeed = MutableStateFlow("0 KB/s")
    val downlinkSpeed: StateFlow<String> = _downlinkSpeed.asStateFlow()

    private val _sessionDurationSeconds = MutableStateFlow(0L)
    val sessionDurationSeconds: StateFlow<Long> = _sessionDurationSeconds.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private const val MAX_HISTORY_SAMPLES = 30
    private val _downSpeedHistoryBps = MutableStateFlow<List<Float>>(emptyList())
    val downSpeedHistoryBps: StateFlow<List<Float>> = _downSpeedHistoryBps.asStateFlow()

    private val _upSpeedHistoryBps = MutableStateFlow<List<Float>>(emptyList())
    val upSpeedHistoryBps: StateFlow<List<Float>> = _upSpeedHistoryBps.asStateFlow()

    val xrayService: XrayServiceManager = XrayServiceManager

    init {
        // Automatically sync XrayServiceManager traffic throughput & sparkline history to UI flows
        scope.launch {
            XrayServiceManager.trafficStats.collect { stats ->
                _uplinkSpeed.value = stats.formattedUpSpeed
                _downlinkSpeed.value = stats.formattedDownSpeed
                if (_status.value == ConnectionStatus.Connected || _status.value == ConnectionStatus.Connecting) {
                    _downSpeedHistoryBps.value = (_downSpeedHistoryBps.value + stats.downlinkSpeedBps.toFloat())
                        .takeLast(MAX_HISTORY_SAMPLES)
                    _upSpeedHistoryBps.value = (_upSpeedHistoryBps.value + stats.uplinkSpeedBps.toFloat())
                        .takeLast(MAX_HISTORY_SAMPLES)
                }
            }
        }
    }

    fun updateStatus(newStatus: ConnectionStatus) {
        _status.value = newStatus
        if (newStatus == ConnectionStatus.Connected || newStatus == ConnectionStatus.Connecting) {
            _errorMessage.value = null
        } else if (newStatus == ConnectionStatus.Disconnected || newStatus == ConnectionStatus.Error) {
            _downSpeedHistoryBps.value = emptyList()
            _upSpeedHistoryBps.value = emptyList()
        }
    }

    fun updateError(message: String?) {
        _errorMessage.value = message
    }

    fun updateActiveServer(name: String?) {
        _activeServerName.value = name
    }

    fun updateSpeeds(up: String, down: String) {
        _uplinkSpeed.value = up
        _downlinkSpeed.value = down
    }

    fun updateDuration(seconds: Long) {
        _sessionDurationSeconds.value = seconds
    }

    fun startVpn(context: Context, profile: Profile) {
        _errorMessage.value = null
        _activeProfile.value = profile
        updateActiveServer(profile.name)
        updateStatus(ConnectionStatus.Connecting)

        val intent = Intent(context, OrcaVpnService::class.java).apply {
            action = OrcaVpnService.ACTION_START
            putExtra("profile_id", profile.id)
            putExtra("profile_name", profile.name)
        }
        androidx.core.content.ContextCompat.startForegroundService(context, intent)
    }

    fun stopVpn(context: Context) {
        _errorMessage.value = null
        val intent = Intent(context, OrcaVpnService::class.java).apply {
            action = OrcaVpnService.ACTION_STOP
        }
        context.startService(intent)
        updateSpeeds("0 KB/s", "0 KB/s")
        updateDuration(0L)
        _downSpeedHistoryBps.value = emptyList()
        _upSpeedHistoryBps.value = emptyList()
        updateStatus(ConnectionStatus.Disconnected)
    }

    suspend fun testNodeDelay(
        profile: Profile,
        settings: com.example.data.preferences.OrcaAppSettings = com.example.data.preferences.OrcaAppSettings()
    ): XrayDelayResult {
        return XrayServiceManager.measureNodeLatency(profile = profile, settings = settings)
    }
}
