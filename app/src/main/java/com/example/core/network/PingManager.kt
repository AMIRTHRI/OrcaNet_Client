package com.example.core.network

import android.util.Log
import com.example.core.xray.XrayCoreBridge
import com.example.data.preferences.OrcaAppSettings
import com.example.model.Profile
import com.example.service.xray.XrayServiceManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL

/**
 * High-performance, concurrent ping and real-delay engine for proxy nodes.
 * - Real TCP 3-way handshake roundtrip measurement with protected sockets
 * - Real Xray-core v26.11.9 outbound proxy handshake + HTTP 204 delay test (`Libv2ray.measureOutboundDelay`)
 * - Real HTTP 204 delay test through active local HTTP/SOCKS5 proxy (`127.0.0.1:10809` / `10808`)
 */
object PingManager {

    private const val TAG = "PingManager"
    const val DEFAULT_HTTP_TEST_URL = "https://www.gstatic.com/generate_204"
    const val CLOUDFLARE_HTTP_TEST_URL = "https://cp.cloudflare.com/generate_204"

    /**
     * Performs a real TCP 3-way handshake to the server's host and port.
     * Protects the socket from VPN routing loops if VPN is active.
     *
     * @return Measured roundtrip time in milliseconds, or -1 if unreachable/timeout.
     */
    suspend fun testTcpPing(
        host: String,
        port: Int,
        timeoutMs: Int = 2500,
        socketProtector: ((Socket) -> Boolean)? = null
    ): Long = withContext(Dispatchers.IO) {
        val cleanHost = com.example.core.config.ConfigBuilder.stripIpBrackets(host)
        if (cleanHost.isBlank() || port !in 1..65535) return@withContext -1L

        val candidateTargets: List<String> = if (com.example.core.config.ConfigBuilder.isIpLiteral(cleanHost)) {
            listOf(cleanHost)
        } else {
            val resolved = com.example.core.config.ConfigBuilder.resolveServerHosts(
                cleanHost,
                network = XrayCoreBridge.getUnderlyingNetwork(),
                timeoutMs = timeoutMs.toLong().coerceAtMost(1200L)
            )[cleanHost].orEmpty()
            resolved.ifEmpty { listOf(cleanHost) }
        }

        var lastErrorMsg: String? = null
        for (target in candidateTargets.take(3)) {
            var socket: Socket? = null
            val start = System.currentTimeMillis()
            try {
                socket = Socket()
                socketProtector?.invoke(socket) ?: XrayCoreBridge.protectJavaSocket(socket)
                val address = InetSocketAddress(target, port)
                socket.connect(address, timeoutMs)
                val elapsed = System.currentTimeMillis() - start
                return@withContext elapsed.coerceAtLeast(1L)
            } catch (e: Exception) {
                lastErrorMsg = e.message
            } finally {
                try {
                    socket?.close()
                } catch (_: Exception) {}
            }
        }
        Log.d(TAG, "TCP ping failed for $cleanHost:$port -> $lastErrorMsg")
        -1L
    }

    /**
     * Measures real HTTP delay by requesting [testUrl] through the local Xray HTTP/SOCKS proxy
     * or direct network connection. Using Proxy.Type.HTTP (10809) ensures domain DNS is resolved
     * remotely inside Xray instead of failing on blocked local DNS.
     */
    suspend fun testHttpDelay(
        testUrl: String = DEFAULT_HTTP_TEST_URL,
        proxyHost: String = "127.0.0.1",
        proxyPort: Int = 10809,
        useProxy: Boolean = false,
        proxyType: Proxy.Type = Proxy.Type.HTTP,
        timeoutMs: Int = 3500
    ): Long = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        val start = System.currentTimeMillis()
        try {
            val url = URL(testUrl)
            connection = if (useProxy) {
                val proxy = Proxy(proxyType, InetSocketAddress(proxyHost, proxyPort))
                url.openConnection(proxy) as HttpURLConnection
            } else {
                url.openConnection() as HttpURLConnection
            }

            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.requestMethod = "GET"

            val responseCode = connection.responseCode
            val elapsed = System.currentTimeMillis() - start
            if (responseCode in 200..399) {
                elapsed.coerceAtLeast(1L)
            } else {
                -1L
            }
        } catch (e: Exception) {
            Log.d(TAG, "HTTP delay test failed -> ${e.message}")
            -1L
        } finally {
            try {
                connection?.disconnect()
            } catch (_: Exception) {}
        }
    }

    private fun isUdpTransport(profile: Profile): Boolean {
        return profile.protocol == com.example.model.ProtocolType.HYSTERIA2 ||
            profile.protocol == com.example.model.ProtocolType.WIREGUARD ||
            profile.transport == com.example.model.TransportType.MKCP ||
            profile.transport == com.example.model.TransportType.QUIC
    }

    /**
     * Tests a single profile with real TCP handshake + real Xray outbound delay probe.
     * UDP-based protocols (Hysteria2, WireGuard, mKCP, QUIC) bypass TCP ping short-circuit
     * and measure delay directly via Xray-core's outbound delay probe.
     * Returns Pair(pingMs, realProxyDelayMs).
     */
    suspend fun testProfile(
        profile: Profile,
        timeoutMs: Int = 3500,
        settings: OrcaAppSettings = OrcaAppSettings()
    ): Pair<Int, Int> = withContext(Dispatchers.IO) {
        if (isUdpTransport(profile)) {
            val res = XrayServiceManager.measureNodeLatency(
                profile = profile,
                settings = settings,
                timeoutMs = timeoutMs.coerceAtLeast(3500)
            )
            if (!res.isSuccess && !res.errorMessage.isNullOrBlank()) {
                val hintSuffix = res.diagnosticHint?.let { " ($it)" }.orEmpty()
                XrayServiceManager.log(
                    "Ping failed for ${profile.name}: ${res.errorMessage}$hintSuffix",
                    com.example.core.xray.XrayLogLevel.WARNING
                )
            }
            val realDelay = if (res.isSuccess && res.delayMs > 0) res.delayMs.toInt() else -1
            return@withContext Pair(realDelay, realDelay)
        }

        val ping = testTcpPing(profile.serverAddress, profile.serverPort, timeoutMs).toInt()
        if (ping <= 0) {
            return@withContext Pair(-1, -1)
        }

        val realDelay = if (XrayCoreBridge.isNativeAvailable()) {
            val res = XrayServiceManager.measureNodeLatency(
                profile = profile,
                settings = settings,
                timeoutMs = timeoutMs.coerceAtLeast(3500)
            )
            if (!res.isSuccess && !res.errorMessage.isNullOrBlank()) {
                val hintSuffix = res.diagnosticHint?.let { " ($it)" }.orEmpty()
                XrayServiceManager.log(
                    "Proxy handshake failed for ${profile.name} (TCP ${ping}ms): ${res.errorMessage}$hintSuffix",
                    com.example.core.xray.XrayLogLevel.WARNING
                )
            }
            if (res.isSuccess && res.delayMs > 0) res.delayMs.toInt() else -1
        } else {
            // Non-native JVM unit test environment: return deterministic TCP handshake latency
            ping
        }
        Pair(ping, realDelay)
    }

    /**
     * Tests all profiles concurrently using a Semaphore to prevent socket exhaustion.
     * Streams results back in real-time.
     */
    suspend fun testAllProfilesConcurrently(
        profiles: List<Profile>,
        maxConcurrency: Int = 8,
        timeoutMs: Int = 3500,
        settings: OrcaAppSettings = OrcaAppSettings(),
        onNodeTested: suspend (profileId: String, pingMs: Int, realDelayMs: Int) -> Unit
    ) = coroutineScope {
        val semaphore = Semaphore(maxConcurrency.coerceIn(1, 16))

        val jobs = profiles.map { profile ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    val (ping, realDelay) = testProfile(profile, timeoutMs, settings)
                    onNodeTested(profile.id, ping, realDelay)
                }
            }
        }
        jobs.awaitAll()
    }

    /**
     * Benchmarks a DNS provider by measuring real DoH HTTPS roundtrip latency (RFC 8484 wire probe)
     * or protected TCP/53 handshake for plain-IP resolvers.
     */
    suspend fun benchmarkDnsServer(
        primaryIp: String,
        dohUrl: String,
        timeoutMs: Int = 2200
    ): Long = withContext(Dispatchers.IO) {
        if (!dohUrl.startsWith("https://", ignoreCase = true)) {
            return@withContext testTcpPing(primaryIp, 53, timeoutMs)
        }
        var connection: HttpURLConnection? = null
        val start = System.currentTimeMillis()
        try {
            val separator = if (dohUrl.contains('?')) "&" else "?"
            val probeUrl = URL("${dohUrl}${separator}dns=AAABAAABAAAAAAAAA3d3dwZnb29nbGUDY29tAAABAAE")
            val underlying = XrayCoreBridge.getUnderlyingNetwork()
            connection = if (underlying != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                underlying.openConnection(probeUrl) as HttpURLConnection
            } else {
                probeUrl.openConnection() as HttpURLConnection
            }
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/dns-message")
            val code = connection.responseCode
            val elapsed = System.currentTimeMillis() - start
            if (code in 200..499) elapsed.coerceAtLeast(1L) else -1L
        } catch (e: Exception) {
            Log.d(TAG, "DoH benchmark failed for $dohUrl: ${e.message}")
            -1L
        } finally {
            try {
                connection?.disconnect()
            } catch (_: Exception) {}
        }
    }

    /**
     * Benchmarks multiple DNS presets concurrently and returns map of provider key -> latency ms (-1 if failed).
     * Each triple is (key/name, primaryIp, dohUrl).
     */
    suspend fun benchmarkDnsServers(
        providers: List<Triple<String, String, String>>,
        timeoutMs: Int = 2200
    ): Map<String, Long> = coroutineScope {
        val jobs = providers.map { (name, primaryIp, dohUrl) ->
            async(Dispatchers.IO) {
                name to benchmarkDnsServer(primaryIp = primaryIp, dohUrl = dohUrl, timeoutMs = timeoutMs)
            }
        }
        jobs.awaitAll().toMap()
    }
}
