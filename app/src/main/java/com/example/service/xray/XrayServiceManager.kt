package com.example.service.xray

import android.content.Context
import android.util.Log
import com.example.core.config.ConfigBuilder
import com.example.core.xray.XrayCoreBridge
import com.example.core.xray.XrayDelayResult
import com.example.core.xray.XrayLogEntry
import com.example.core.xray.XrayLogLevel
import com.example.core.xray.XrayState
import com.example.core.xray.XrayTrafficStats
import com.example.data.preferences.CoreBackend
import com.example.data.preferences.OrcaAppSettings
import com.example.model.Profile
import com.example.model.ProtocolType
import com.example.model.SecurityType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * High-level Kotlin Service Layer for managing Xray-core v26.11.9 proxy connections.
 */
object XrayServiceManager {

    private const val TAG = "XrayServiceManager"

    private val scope = CoroutineScope(Dispatchers.IO)
    private val mutex = Mutex()

    private val _state = MutableStateFlow(XrayState.STOPPED)
    val state: StateFlow<XrayState> = _state.asStateFlow()

    private val _trafficStats = MutableStateFlow(XrayTrafficStats())
    val trafficStats: StateFlow<XrayTrafficStats> = _trafficStats.asStateFlow()

    private val _activeProfile = MutableStateFlow<Profile?>(null)
    val activeProfile: StateFlow<Profile?> = _activeProfile.asStateFlow()

    private val _activeConfigJson = MutableStateFlow<String?>(null)
    val activeConfigJson: StateFlow<String?> = _activeConfigJson.asStateFlow()

    private val _logs = MutableSharedFlow<XrayLogEntry>(replay = 100)
    val logs: SharedFlow<XrayLogEntry> = _logs.asSharedFlow()

    private var statsJob: Job? = null
    private var sessionStartTimeMs: Long = 0L

    init {
        XrayCoreBridge.registerLogListener { status, message ->
            val level = when {
                status != 0L ||
                    message.contains("failed to", ignoreCase = true) ||
                    message.contains("error", ignoreCase = true) ||
                    message.contains("panic", ignoreCase = true) ||
                    message.contains("unknown field", ignoreCase = true) ||
                    message.contains("rejected", ignoreCase = true) -> XrayLogLevel.ERROR
                message.contains("warning", ignoreCase = true) -> XrayLogLevel.WARNING
                else -> XrayLogLevel.DEBUG
            }
            log(message, level)
        }
    }

    /**
     * Starts Xray-core with the given profile, settings, optional relay profile, and TUN fd.
     */
    suspend fun startProxy(
        context: Context,
        profile: Profile,
        settings: OrcaAppSettings = OrcaAppSettings(),
        relayProfile: Profile? = null,
        tunFd: Int = 0,
        socketProtector: ((Int) -> Boolean)? = null,
        preResolvedHosts: Map<String, List<String>> = emptyMap()
    ): Result<Unit> = mutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                _state.value = XrayState.INITIALIZING
                log("Initializing ${XrayCoreBridge.getVersion()} for ${profile.name} [${profile.protocol}]")

                // 0. Pre-flight profile validation so invalid fields fail with clear diagnostics
                val profileCheck = validateProfile(profile)
                if (profileCheck.isFailure) {
                    val ex = profileCheck.exceptionOrNull() ?: IllegalArgumentException("Invalid proxy profile")
                    log("Profile validation failed: ${ex.message}", XrayLogLevel.ERROR)
                    _state.value = XrayState.ERROR
                    _activeProfile.value = null
                    return@withContext Result.failure(ex)
                }

                if (settings.coreBackend == CoreBackend.SING_BOX) {
                    log("sing-box native AAR not bundled; executing tunnel via native Xray-core v26.11.9", XrayLogLevel.WARNING)
                }

                // 1. Initialize Go environment & GeoIP/GeoSite assets
                XrayCoreBridge.initEnvironment(context)
                val geoReady = XrayCoreBridge.hasGeoAsset("geoip.dat") &&
                    XrayCoreBridge.hasGeoAsset("geosite.dat")
                if (!geoReady) {
                    log(
                        "GeoIP/GeoSite databases missing or incomplete; using safe built-in domain rules",
                        XrayLogLevel.WARNING
                    )
                }

                // 2. Register socket protector
                if (socketProtector != null) {
                    XrayCoreBridge.registerSocketProtector(socketProtector)
                    log("Registered Android VPN socket protector")
                }

                // 3. Generate Xray JSON configuration (with native "tun" inbound when tunFd > 0)
                _state.value = XrayState.CONNECTING
                val configJson = ConfigBuilder.buildXrayConfig(
                    profile = profile,
                    settings = settings,
                    relayProfile = relayProfile,
                    includeTunInbound = tunFd > 0,
                    includeLocalInbounds = true,
                    preResolvedHosts = preResolvedHosts,
                    hasGeoAssets = geoReady
                )
                val configValidation = testConfig(configJson)
                if (configValidation.isFailure) {
                    val ex = configValidation.exceptionOrNull() ?: IllegalArgumentException("Invalid generated config")
                    log("Generated Xray config failed validation: ${ex.message}", XrayLogLevel.ERROR)
                    _state.value = XrayState.ERROR
                    _activeProfile.value = null
                    return@withContext Result.failure(ex)
                }

                _activeConfigJson.value = configJson
                _activeProfile.value = profile

                val features = buildList {
                    if (tunFd > 0) add("TUN(fd=$tunFd)")
                    if (settings.isFragmentEnabled && ConfigBuilder.supportsTcpFragment(profile)) {
                        add("Fragment(${settings.fragmentPackets})")
                    }
                    if (settings.isMuxEnabled && ConfigBuilder.supportsMux(profile)) {
                        add("Mux(${settings.muxConcurrency})")
                    }
                    if (settings.isGamingModeEnabled) add("Gaming")
                    if (settings.utlsFingerprint != "none") add("uTLS(${settings.utlsFingerprint})")
                    if (settings.isMultiHopEnabled && relayProfile != null) add("Chain(${relayProfile.name} -> ${profile.name})")
                    if (preResolvedHosts.isNotEmpty()) add("Hosts(${preResolvedHosts.size})")
                    add("DNS(${settings.dnsProviderName})")
                }
                log("Generated Xray v26.11.9 config (${configJson.length} bytes) • ${features.joinToString(", ")}")

                // 4. Start native Xray core loop
                val startResult = XrayCoreBridge.startCore(configJson, tunFd = tunFd)
                if (startResult.isFailure) {
                    val ex = startResult.exceptionOrNull() ?: Exception("Unknown error launching Xray-core")
                    log("Failed to start Xray-core: ${ex.message}", XrayLogLevel.ERROR)
                    _state.value = XrayState.ERROR
                    _activeProfile.value = null
                    return@withContext Result.failure(ex)
                }

                sessionStartTimeMs = System.currentTimeMillis()
                _state.value = XrayState.CONNECTED
                log("Xray-core active and tunneling -> ${profile.serverAddress}:${profile.serverPort}")

                // 5. Start real-time traffic statistics polling
                startTrafficMonitor()

                Result.success(Unit)
            } catch (e: Exception) {
                Log.e(TAG, "Error starting Xray proxy: ${e.message}", e)
                log("Exception starting Xray proxy: ${e.message}", XrayLogLevel.ERROR)
                _state.value = XrayState.ERROR
                Result.failure(e)
            }
        }
    }

    /**
     * Gracefully stops the active Xray proxy connection.
     */
    suspend fun stopProxy(): Result<Unit> = mutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                if (_state.value == XrayState.STOPPED && !XrayCoreBridge.isRunning()) {
                    return@withContext Result.success(Unit)
                }

                _state.value = XrayState.DISCONNECTING
                log("Stopping Xray proxy connection...")

                statsJob?.cancel()
                statsJob = null

                val stopResult = XrayCoreBridge.stopCore()
                _trafficStats.value = XrayTrafficStats()
                _state.value = XrayState.STOPPED
                _activeProfile.value = null
                _activeConfigJson.value = null

                log("Xray proxy disconnected successfully")
                stopResult
            } catch (e: Exception) {
                Log.e(TAG, "Error stopping Xray proxy: ${e.message}", e)
                log("Error stopping Xray proxy: ${e.message}", XrayLogLevel.ERROR)
                _state.value = XrayState.ERROR
                Result.failure(e)
            }
        }
    }

    /**
     * Seamlessly restarts the proxy with a new or updated profile.
     */
    suspend fun restartProxy(
        context: Context,
        profile: Profile,
        settings: OrcaAppSettings = OrcaAppSettings(),
        relayProfile: Profile? = null,
        tunFd: Int = 0,
        socketProtector: ((Int) -> Boolean)? = null
    ): Result<Unit> {
        _state.value = XrayState.RECONNECTING
        log("Restarting Xray proxy connection to ${profile.name}...")
        stopProxy()
        return startProxy(context, profile, settings, relayProfile, tunFd, socketProtector)
    }

    private val DEFAULT_PROBE_FALLBACKS = listOf(
        "https://www.gstatic.com/generate_204",
        "https://cp.cloudflare.com/generate_204",
        "https://detectportal.firefox.com/success.txt",
        "http://www.gstatic.com/generate_204"
    )

    internal fun isEofOrProbeBlockedError(message: String?): Boolean {
        val m = message?.lowercase().orEmpty()
        return m.contains("eof") ||
            m.contains("closed pipe") ||
            m.contains("connection reset") ||
            m.contains("broken pipe") ||
            m.contains("timed out") ||
            m.contains("timeout")
    }

    internal fun buildDiagnosticHint(
        errorMessage: String?,
        profile: Profile,
        settings: OrcaAppSettings,
        fragmentBypassWorked: Boolean = false
    ): String? {
        if (fragmentBypassWorked) {
            return "Fragment caused TLS EOF on this node — disable Fragment for CDN/REALITY"
        }
        val m = errorMessage?.lowercase().orEmpty()
        if (m.isBlank()) return null
        return when {
            m.contains("eof") || m.contains("closed pipe") || m.contains("connection reset") -> when {
                settings.isFragmentEnabled && ConfigBuilder.supportsTcpFragment(profile) ->
                    "TLS/stream EOF during probe — try disabling Fragment or switching probe to Cloudflare 204"
                profile.security == SecurityType.REALITY ->
                    "REALITY handshake rejected/closed (EOF) — verify pbk, sid, SNI & system clock"
                profile.transport == com.example.model.TransportType.GRPC ||
                    profile.transport == com.example.model.TransportType.WS ||
                    profile.transport == com.example.model.TransportType.SPLIT_HTTP ->
                    "CDN/Edge closed probe stream (EOF) — try switching probe endpoint to Cloudflare 204"
                else ->
                    "Remote node closed connection unexpectedly (EOF)"
            }
            m.contains("timed out") || m.contains("timeout") ->
                "Handshake timed out — check server reachability or toggle Anti-DPI Fragment"
            m.contains("x509") || m.contains("certificate") ->
                "TLS certificate/SNI mismatch — verify SNI or Allow Insecure setting"
            else -> null
        }
    }

    /**
     * Measures real roundtrip delay through Xray-core (`measureDelay` for active node,
     * `Libv2ray.measureOutboundDelay` with inbound-free config for candidate/offline testing,
     * or protected TCP handshake fallback in JVM unit tests).
     * Automatically retries up to 2 fallback captive-portal endpoints if native probing encounters
     * `EOF` or probe-host blocking, and diagnoses Fragment-induced TLS EOFs.
     */
    suspend fun measureNodeLatency(
        profile: Profile,
        settings: OrcaAppSettings = OrcaAppSettings(),
        timeoutMs: Int = 4000,
        dispatcher: CoroutineDispatcher = Dispatchers.IO,
        relayProfile: Profile? = null
    ): XrayDelayResult = withContext(dispatcher) {
        val primaryUrl = settings.testUrl.ifBlank { "https://www.gstatic.com/generate_204" }
        val probeCandidates = (listOf(primaryUrl) + DEFAULT_PROBE_FALLBACKS).distinct()

        // If testing the active connected tunnel on native hardware, probe through the live loop
        if (XrayCoreBridge.isNativeAvailable() &&
            XrayCoreBridge.isRunning() &&
            _activeProfile.value?.id == profile.id
        ) {
            var lastRes = XrayCoreBridge.measureActiveTunnelDelay(
                testUrl = primaryUrl,
                timeoutMs = timeoutMs,
                dispatcher = dispatcher
            )
            if (lastRes.isSuccess) {
                return@withContext lastRes.copy(probedUrl = primaryUrl)
            }
            if (isEofOrProbeBlockedError(lastRes.errorMessage)) {
                for (fallbackUrl in probeCandidates.drop(1).take(2)) {
                    val alt = XrayCoreBridge.measureActiveTunnelDelay(
                        testUrl = fallbackUrl,
                        timeoutMs = timeoutMs,
                        dispatcher = dispatcher
                    )
                    if (alt.isSuccess) {
                        log(
                            "Latency probe (${profile.name}) recovered via $fallbackUrl (${alt.delayMs} ms)",
                            XrayLogLevel.INFO
                        )
                        return@withContext alt.copy(probedUrl = fallbackUrl)
                    }
                    lastRes = alt
                }
            }
            val hint = buildDiagnosticHint(lastRes.errorMessage, profile, settings)
            if (!lastRes.errorMessage.isNullOrBlank()) {
                log("Latency probe (${profile.name}) error: ${lastRes.errorMessage}", XrayLogLevel.WARNING)
            }
            return@withContext lastRes.copy(probedUrl = primaryUrl, diagnosticHint = hint)
        }

        val profileCheck = validateProfile(profile)
        if (profileCheck.isFailure) {
            val reason = profileCheck.exceptionOrNull()?.message ?: "Invalid profile"
            log("Latency probe skipped (${profile.name}): $reason", XrayLogLevel.WARNING)
            return@withContext XrayDelayResult(
                delayMs = -1L,
                isSuccess = false,
                errorMessage = reason,
                probedUrl = primaryUrl
            )
        }

        val nativeAvailable = XrayCoreBridge.isNativeAvailable()
        val preResolvedHosts = if (
            nativeAvailable &&
            !ConfigBuilder.isIpLiteral(profile.serverAddress)
        ) {
            ConfigBuilder.resolveServerHosts(
                profile.serverAddress,
                relayProfile?.serverAddress,
                network = XrayCoreBridge.getUnderlyingNetwork(),
                timeoutMs = 1200L
            )
        } else {
            emptyMap()
        }

        // Build a geo-free, inbound-free config so Libv2ray.measureOutboundDelay probes never fail on Geo assets or port collisions
        val configJson = try {
            ConfigBuilder.buildDelayTestConfig(
                profile = profile,
                settings = settings,
                relayProfile = relayProfile,
                preResolvedHosts = preResolvedHosts
            )
        } catch (e: Exception) {
            log("Failed to build latency check config for ${profile.name}: ${e.message}", XrayLogLevel.WARNING)
            null
        }

        var res = XrayCoreBridge.measureOutboundDelay(
            serverAddress = profile.serverAddress,
            serverPort = profile.serverPort,
            configJson = configJson,
            testUrl = primaryUrl,
            timeoutMs = timeoutMs,
            dispatcher = dispatcher
        )
        if (res.isSuccess) {
            return@withContext res.copy(probedUrl = primaryUrl)
        }

        if (nativeAvailable && isEofOrProbeBlockedError(res.errorMessage)) {
            for (fallbackUrl in probeCandidates.drop(1).take(2)) {
                val alt = XrayCoreBridge.measureOutboundDelay(
                    serverAddress = profile.serverAddress,
                    serverPort = profile.serverPort,
                    configJson = configJson,
                    testUrl = fallbackUrl,
                    timeoutMs = timeoutMs,
                    dispatcher = dispatcher
                )
                if (alt.isSuccess) {
                    return@withContext alt.copy(probedUrl = fallbackUrl)
                }
                res = alt
            }

            if (settings.isFragmentEnabled && ConfigBuilder.supportsTcpFragment(profile)) {
                val noFragConfig = runCatching {
                    ConfigBuilder.buildDelayTestConfig(
                        profile = profile,
                        settings = settings,
                        relayProfile = relayProfile,
                        preResolvedHosts = preResolvedHosts,
                        allowFragment = false
                    )
                }.getOrNull()
                if (noFragConfig != null) {
                    val noFragRes = XrayCoreBridge.measureOutboundDelay(
                        serverAddress = profile.serverAddress,
                        serverPort = profile.serverPort,
                        configJson = noFragConfig,
                        testUrl = primaryUrl,
                        timeoutMs = timeoutMs,
                        dispatcher = dispatcher
                    )
                    if (noFragRes.isSuccess) {
                        val hint = buildDiagnosticHint(res.errorMessage, profile, settings, fragmentBypassWorked = true)
                        return@withContext noFragRes.copy(probedUrl = primaryUrl, diagnosticHint = hint)
                    }
                }
            }
        }

        val hint = buildDiagnosticHint(res.errorMessage, profile, settings)
        if (!res.errorMessage.isNullOrBlank()) {
            log("Latency probe (${profile.name}) error: ${res.errorMessage}", XrayLogLevel.WARNING)
        }
        res.copy(probedUrl = primaryUrl, diagnosticHint = hint)
    }

    /**
     * Validates profile fields before starting Xray-core so misconfigurations produce clear errors.
     */
    fun validateProfile(profile: Profile): Result<Unit> {
        if (profile.serverAddress.isBlank()) {
            return Result.failure(IllegalArgumentException("Server address is empty"))
        }
        if (profile.serverPort !in 1..65535) {
            return Result.failure(IllegalArgumentException("Invalid server port: ${profile.serverPort}"))
        }
        when (profile.protocol) {
            ProtocolType.VLESS -> {
                if (profile.uuid.isBlank()) {
                    return Result.failure(IllegalArgumentException("VLESS UUID is missing"))
                }
            }
            ProtocolType.VMESS -> {
                if (profile.uuid.isBlank()) {
                    return Result.failure(IllegalArgumentException("VMess UUID is missing"))
                }
            }
            ProtocolType.TROJAN -> {
                if (profile.password.isBlank()) {
                    return Result.failure(IllegalArgumentException("Trojan password is missing"))
                }
            }
            ProtocolType.SHADOWSOCKS -> {
                if (profile.password.isBlank()) {
                    return Result.failure(IllegalArgumentException("Shadowsocks password is missing"))
                }
            }
            ProtocolType.HYSTERIA2 -> {
                if (profile.password.isBlank()) {
                    return Result.failure(IllegalArgumentException("Hysteria2 auth password is missing"))
                }
            }
            ProtocolType.WIREGUARD -> {
                if (profile.privateKey.isBlank() || profile.peerPublicKey.isBlank()) {
                    return Result.failure(IllegalArgumentException("WireGuard secret or peer public key is missing"))
                }
            }
            ProtocolType.TUIC -> {
                return Result.failure(IllegalArgumentException("TUIC outbound is not supported by Xray-core v26.11.9"))
            }
            else -> {}
        }
        if (profile.security == SecurityType.REALITY && profile.publicKey.isBlank()) {
            return Result.failure(IllegalArgumentException("REALITY public key (pbk) is missing"))
        }
        return Result.success(Unit)
    }

    /**
     * Validates Xray JSON syntax and deep protocol/transport/routing structure.
     */
    fun testConfig(configJson: String): Result<Unit> {
        return try {
            val root = JSONObject(configJson)
            if (!root.has("outbounds")) {
                return Result.failure(IllegalArgumentException("Configuration missing 'outbounds' array"))
            }
            val outbounds = root.getJSONArray("outbounds")
            if (outbounds.length() == 0) {
                return Result.failure(IllegalArgumentException("Configuration 'outbounds' array cannot be empty"))
            }
            val inbounds = root.optJSONArray("inbounds")
            if (inbounds != null) {
                for (i in 0 until inbounds.length()) {
                    val inbound = inbounds.getJSONObject(i)
                    if (inbound.has("port")) {
                        val port = inbound.optInt("port", -1)
                        if (port !in 1..65535) {
                            return Result.failure(IllegalArgumentException("Inbound at index $i has invalid port: $port"))
                        }
                    }
                }
            }

            for (i in 0 until outbounds.length()) {
                val outbound = outbounds.getJSONObject(i)
                val protocol = outbound.optString("protocol", "").trim().lowercase()
                if (protocol.isEmpty()) {
                    return Result.failure(IllegalArgumentException("Outbound at index $i is missing 'protocol'"))
                }
                val settings = outbound.optJSONObject("settings")
                if (settings != null) {
                    when (protocol) {
                        "vless", "vmess" -> {
                            val vnext = settings.optJSONArray("vnext")
                                ?: return Result.failure(IllegalArgumentException("$protocol outbound[$i] missing 'vnext'"))
                            if (vnext.length() == 0) {
                                return Result.failure(IllegalArgumentException("$protocol outbound[$i] has empty 'vnext'"))
                            }
                            val node = vnext.getJSONObject(0)
                            if (node.optString("address").isBlank()) {
                                return Result.failure(IllegalArgumentException("$protocol outbound[$i] missing server address"))
                            }
                            val port = node.optInt("port", -1)
                            if (port !in 1..65535) {
                                return Result.failure(IllegalArgumentException("$protocol outbound[$i] invalid port: $port"))
                            }
                            val users = node.optJSONArray("users")
                            if (users == null || users.length() == 0 || users.getJSONObject(0).optString("id").isBlank()) {
                                return Result.failure(IllegalArgumentException("$protocol outbound[$i] missing user UUID"))
                            }
                        }
                        "trojan", "shadowsocks" -> {
                            val servers = settings.optJSONArray("servers")
                                ?: return Result.failure(IllegalArgumentException("$protocol outbound[$i] missing 'servers'"))
                            if (servers.length() == 0) {
                                return Result.failure(IllegalArgumentException("$protocol outbound[$i] has empty 'servers'"))
                            }
                            val srv = servers.getJSONObject(0)
                            if (srv.optString("address").isBlank()) {
                                return Result.failure(IllegalArgumentException("$protocol outbound[$i] missing server address"))
                            }
                            val port = srv.optInt("port", -1)
                            if (port !in 1..65535) {
                                return Result.failure(IllegalArgumentException("$protocol outbound[$i] invalid port: $port"))
                            }
                            if (srv.optString("password").isBlank()) {
                                return Result.failure(IllegalArgumentException("$protocol outbound[$i] missing password"))
                            }
                        }
                        "socks" -> {
                            val servers = settings.optJSONArray("servers")
                                ?: return Result.failure(IllegalArgumentException("socks outbound[$i] missing 'servers'"))
                            if (servers.length() == 0 || servers.getJSONObject(0).optString("address").isBlank()) {
                                return Result.failure(IllegalArgumentException("socks outbound[$i] missing server address"))
                            }
                            val port = servers.getJSONObject(0).optInt("port", -1)
                            if (port !in 1..65535) {
                                return Result.failure(IllegalArgumentException("socks outbound[$i] invalid port: $port"))
                            }
                        }
                        "hysteria" -> {
                            if (settings.optString("address").isBlank()) {
                                return Result.failure(IllegalArgumentException("hysteria outbound[$i] missing address"))
                            }
                            val port = settings.optInt("port", -1)
                            if (port !in 1..65535) {
                                return Result.failure(IllegalArgumentException("hysteria outbound[$i] invalid port: $port"))
                            }
                        }
                        "wireguard" -> {
                            if (settings.optString("secretKey").isBlank()) {
                                return Result.failure(IllegalArgumentException("wireguard outbound[$i] missing secretKey"))
                            }
                            val peers = settings.optJSONArray("peers")
                            if (peers == null || peers.length() == 0) {
                                return Result.failure(IllegalArgumentException("wireguard outbound[$i] missing peers"))
                            }
                            val peer = peers.getJSONObject(0)
                            if (peer.optString("publicKey").isBlank() || peer.optString("endpoint").isBlank()) {
                                return Result.failure(IllegalArgumentException("wireguard outbound[$i] missing peer publicKey or endpoint"))
                            }
                        }
                    }
                }

                val stream = outbound.optJSONObject("streamSettings")
                if (stream != null) {
                    val security = stream.optString("security", "").trim().lowercase()
                    if (security == "reality") {
                        val reality = stream.optJSONObject("realitySettings")
                            ?: return Result.failure(IllegalArgumentException("Outbound[$i] missing realitySettings"))
                        if (reality.optString("publicKey").isBlank()) {
                            return Result.failure(IllegalArgumentException("Outbound[$i] missing REALITY publicKey"))
                        }
                    }
                    if (protocol == "hysteria") {
                        val hyst = stream.optJSONObject("hysteriaSettings")
                        if (hyst == null || hyst.optString("auth").isBlank()) {
                            return Result.failure(IllegalArgumentException("hysteria outbound[$i] missing hysteriaSettings.auth"))
                        }
                    }
                }
            }

            val routing = root.optJSONObject("routing")
            val rules = routing?.optJSONArray("rules")
            if (rules != null) {
                for (i in 0 until rules.length()) {
                    val rule = rules.optJSONObject(i)
                        ?: return Result.failure(IllegalArgumentException("Routing rule at index $i is not a JSON object"))
                    if (rule.optString("outboundTag").isBlank() && rule.optString("balancerTag").isBlank()) {
                        return Result.failure(IllegalArgumentException("Routing rule at index $i missing outboundTag"))
                    }
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    enum class CoreTestStatus {
        PASSED,
        WARNING,
        FAILED
    }

    data class CoreSelfTestCheck(
        val id: String,
        val title: String,
        val titleFa: String,
        val status: CoreTestStatus,
        val detail: String
    )

    data class CoreSelfTestReport(
        val coreVersion: String,
        val abiSummary: String,
        val isNativeLoaded: Boolean,
        val geoAssetsReady: Boolean,
        val checks: List<CoreSelfTestCheck>,
        val timestampMs: Long = System.currentTimeMillis()
    ) {
        val overallPassed: Boolean
            get() = checks.none { it.status == CoreTestStatus.FAILED }
    }

    /**
     * Executes an end-to-end Core Self-Test covering:
     * 1. Native `libv2ray` / `libgojni.so` JNI load & CPU ABI
     * 2. GeoIP & GeoSite routing asset extraction
     * 3. Baseline Xray JSON config schema & validator
     * 4. Active node validation + full Xray v26.11.9 config generation
     * 5. Outbound real-delay handshake probe through core
     */
    suspend fun runCoreSelfTest(
        context: Context,
        activeProfile: Profile? = null,
        settings: OrcaAppSettings = OrcaAppSettings(),
        relayProfile: Profile? = null,
        dispatcher: CoroutineDispatcher = Dispatchers.IO
    ): CoreSelfTestReport = withContext(dispatcher) {
        val checks = mutableListOf<CoreSelfTestCheck>()

        XrayCoreBridge.initEnvironment(context)
        val isNative = XrayCoreBridge.isNativeAvailable()
        val version = XrayCoreBridge.getVersion()
        val abiSummary = XrayCoreBridge.getSupportedAbiSummary()

        checks += CoreSelfTestCheck(
            id = "native_core",
            title = "Native Xray Engine & ABI",
            titleFa = "هسته بومی Xray و معماری پردازنده",
            status = if (isNative) CoreTestStatus.PASSED else CoreTestStatus.WARNING,
            detail = if (isNative) {
                "$version • ABI: $abiSummary"
            } else {
                "$version • JVM simulation mode (native libgojni.so runs on Android device)"
            }
        )

        val missingAssets = XrayCoreBridge.getMissingGeoAssets()
        val geoReady = missingAssets.isEmpty()
        checks += CoreSelfTestCheck(
            id = "geo_assets",
            title = "GeoIP & GeoSite Assets",
            titleFa = "فایل‌های مسیریابی GeoIP و GeoSite",
            status = when {
                geoReady -> CoreTestStatus.PASSED
                missingAssets.contains("geoip.dat") || missingAssets.contains("geosite.dat") -> CoreTestStatus.WARNING
                else -> CoreTestStatus.PASSED
            },
            detail = if (geoReady) {
                "geoip.dat, geosite.dat, geoip-only-cn-private.dat verified"
            } else {
                "Missing/unextracted: ${missingAssets.joinToString(", ")}"
            }
        )

        val baselineJson = """
            {
              "log": { "loglevel": "warning" },
              "inbounds": [{ "tag": "socks-test", "port": 10808, "listen": "127.0.0.1", "protocol": "socks" }],
              "outbounds": [{ "tag": "direct", "protocol": "freedom" }, { "tag": "block", "protocol": "blackhole" }]
            }
        """.trimIndent()
        val baselineValid = testConfig(baselineJson)
        checks += CoreSelfTestCheck(
            id = "baseline_schema",
            title = "Core Config Validator",
            titleFa = "اعتبارسنجی ساختار هسته Xray",
            status = if (baselineValid.isSuccess) CoreTestStatus.PASSED else CoreTestStatus.FAILED,
            detail = if (baselineValid.isSuccess) {
                "Inbound/outbound schema validation passed"
            } else {
                baselineValid.exceptionOrNull()?.message ?: "Config validator failed"
            }
        )

        if (activeProfile == null) {
            checks += CoreSelfTestCheck(
                id = "active_config",
                title = "Active Node Config Generation",
                titleFa = "تولید کانفیگ سرور فعال",
                status = CoreTestStatus.WARNING,
                detail = "No active server selected — import or select a node to test full outbound config"
            )
            checks += CoreSelfTestCheck(
                id = "outbound_probe",
                title = "Outbound Handshake & Real Delay",
                titleFa = "تست اتصال واقعی و پینگ هسته",
                status = CoreTestStatus.WARNING,
                detail = "Skipped (no active node selected)"
            )
        } else {
            val profileValid = validateProfile(activeProfile)
            if (profileValid.isFailure) {
                checks += CoreSelfTestCheck(
                    id = "active_config",
                    title = "Active Node Config Generation",
                    titleFa = "تولید کانفیگ سرور فعال",
                    status = CoreTestStatus.FAILED,
                    detail = profileValid.exceptionOrNull()?.message ?: "Invalid profile"
                )
                checks += CoreSelfTestCheck(
                    id = "outbound_probe",
                    title = "Outbound Handshake & Real Delay",
                    titleFa = "تست اتصال واقعی و پینگ هسته",
                    status = CoreTestStatus.FAILED,
                    detail = "Skipped due to invalid profile fields"
                )
            } else {
                val builtJson = runCatching {
                    ConfigBuilder.buildXrayConfig(
                        profile = activeProfile,
                        settings = settings,
                        relayProfile = relayProfile,
                        includeTunInbound = true,
                        includeLocalInbounds = true,
                        hasGeoAssets = geoReady
                    )
                }.getOrNull()
                val builtCheck = if (builtJson != null) testConfig(builtJson) else Result.failure(IllegalStateException("Config build failed"))
                checks += CoreSelfTestCheck(
                    id = "active_config",
                    title = "Active Node Config Generation",
                    titleFa = "تولید کانفیگ سرور فعال",
                    status = if (builtCheck.isSuccess) CoreTestStatus.PASSED else CoreTestStatus.FAILED,
                    detail = if (builtCheck.isSuccess && builtJson != null) {
                        "${activeProfile.name} (${activeProfile.protocol}/${activeProfile.transport}/${activeProfile.security}) • ${builtJson.length}B • ${settings.routingPreference.name}"
                    } else {
                        builtCheck.exceptionOrNull()?.message ?: "Generated config invalid"
                    }
                )

                val delayRes = measureNodeLatency(
                    profile = activeProfile,
                    settings = settings,
                    timeoutMs = 4500,
                    dispatcher = dispatcher,
                    relayProfile = relayProfile
                )
                checks += CoreSelfTestCheck(
                    id = "outbound_probe",
                    title = "Outbound Handshake & Real Delay",
                    titleFa = "تست اتصال واقعی و پینگ هسته",
                    status = if (delayRes.isSuccess && delayRes.delayMs > 0) CoreTestStatus.PASSED else CoreTestStatus.FAILED,
                    detail = if (delayRes.isSuccess && delayRes.delayMs > 0) {
                        "Verified ${delayRes.delayMs} ms via ${settings.testUrl.ifBlank { "gstatic generate_204" }}"
                    } else {
                        delayRes.errorMessage ?: "Outbound probe timed out or unreachable"
                    }
                )
            }
        }

        CoreSelfTestReport(
            coreVersion = version,
            abiSummary = abiSummary,
            isNativeLoaded = isNative,
            geoAssetsReady = geoReady,
            checks = checks
        )
    }

    fun getSessionDurationSeconds(): Long {
        return if (_state.value == XrayState.CONNECTED && sessionStartTimeMs > 0) {
            (System.currentTimeMillis() - sessionStartTimeMs) / 1000
        } else 0L
    }

    fun getCoreVersion(): String = XrayCoreBridge.getVersion()

    fun log(message: String, level: XrayLogLevel = XrayLogLevel.INFO) {
        val entry = XrayLogEntry(
            timestamp = System.currentTimeMillis(),
            level = level,
            message = message,
            tag = TAG
        )
        when (level) {
            XrayLogLevel.DEBUG -> Log.d(TAG, message)
            XrayLogLevel.INFO -> Log.i(TAG, message)
            XrayLogLevel.WARNING -> Log.w(TAG, message)
            XrayLogLevel.ERROR -> Log.e(TAG, message)
        }
        scope.launch {
            _logs.emit(entry)
        }
    }

    private fun startTrafficMonitor() {
        statsJob?.cancel()
        statsJob = scope.launch {
            while (isActive && _state.value == XrayState.CONNECTED) {
                delay(1000)
                try {
                    val stats = XrayCoreBridge.queryTrafficStats()
                    _trafficStats.value = stats
                } catch (e: Exception) {
                    Log.w(TAG, "Error updating traffic stats: ${e.message}")
                }
            }
        }
    }
}
