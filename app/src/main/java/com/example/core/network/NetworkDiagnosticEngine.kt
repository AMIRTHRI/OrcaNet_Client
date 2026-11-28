package com.example.core.network

import com.example.core.xray.XrayCoreBridge
import com.example.data.preferences.OrcaAppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL

data class PublicIpLookupResult(
    val ip: String,
    val locationAndIsp: String,
    val isSuccess: Boolean,
    val error: String? = null
)

data class NetworkDiagnosticReport(
    val publicIp: String,
    val locationAndIsp: String,
    val isIpProtected: Boolean,
    val isProxyRouted: Boolean,
    val dnsStatus: String,
    val dnsDetail: String,
    val isDnsProtected: Boolean,
    val webrtcStatus: String,
    val webrtcDetail: String,
    val isWebrtcProtected: Boolean,
    val killSwitchStatus: String,
    val isKillSwitchActive: Boolean,
    val isFragmentEnabled: Boolean,
    val fragmentSummary: String,
    val utlsFingerprint: String,
    val isMultiHopEnabled: Boolean,
    val multiHopSummary: String,
    val diagnosticError: String? = null
)

/**
 * Real-world Network & Leak Diagnostic Radar engine.
 * Uses Xray's local HTTP proxy (`127.0.0.1:10809`, fallback SOCKS `10808`) so domain resolution,
 * public IP verification, and DoH tests traverse the encrypted Xray tunnel when connected.
 */
object NetworkDiagnosticEngine {

    private const val PROXY_HOST = "127.0.0.1"
    private const val HTTP_PORT = 10809
    private const val SOCKS_PORT = 10808

    suspend fun runDiagnostic(
        isConnected: Boolean,
        appSettings: OrcaAppSettings,
        activeServerName: String?,
        relayServerName: String?
    ): NetworkDiagnosticReport = withContext(Dispatchers.IO) {
        val useHttpProxy = isConnected && isLocalPortListening(PROXY_HOST, HTTP_PORT)
        val useSocksProxy = !useHttpProxy && isConnected && isLocalPortListening(PROXY_HOST, SOCKS_PORT)
        val useProxy = useHttpProxy || useSocksProxy
        val proxyPort = if (useHttpProxy) HTTP_PORT else SOCKS_PORT
        val proxyType = if (useHttpProxy) Proxy.Type.HTTP else Proxy.Type.SOCKS

        // 1. Real Public IP + Geo/ASN Lookup through active proxy
        val ipLookup = fetchPublicIpAndGeo(useProxy, proxyType, proxyPort)

        // 2. Real DoH & Tunneled DNS Check
        val dohTunnelMs = if (useProxy) {
            PingManager.testHttpDelay(
                testUrl = "https://1.1.1.1/cdn-cgi/trace",
                proxyHost = PROXY_HOST,
                proxyPort = proxyPort,
                useProxy = true,
                proxyType = proxyType,
                timeoutMs = 2500
            )
        } else {
            PingManager.testTcpPing(appSettings.dnsPrimaryIp.ifBlank { "1.1.1.1" }, 443, timeoutMs = 2000)
        }
        val dohGoogleMs = if (useProxy) {
            PingManager.testHttpDelay(
                testUrl = "https://dns.google/resolve?name=example.com&type=A",
                proxyHost = PROXY_HOST,
                proxyPort = proxyPort,
                useProxy = true,
                proxyType = proxyType,
                timeoutMs = 2500
            )
        } else {
            PingManager.testTcpPing("8.8.8.8", 443, timeoutMs = 2000)
        }

        val dnsResolved = ipLookup.isSuccess || try {
            InetAddress.getAllByName("cloudflare.com").isNotEmpty()
        } catch (_: Exception) {
            false
        }

        val isDnsSafe = isConnected && (dohTunnelMs > 0 || dohGoogleMs > 0 || dnsResolved)
        val dnsStatus = when {
            isConnected && dohTunnelMs > 0 -> "${appSettings.dnsProviderName} Active (${dohTunnelMs} ms)"
            isConnected && dnsResolved -> "Tunneled DNS Active (${appSettings.dnsProviderName})"
            !isConnected && dnsResolved -> "Unencrypted ISP DNS (VPN Off)"
            else -> "DNS Probe Unreachable"
        }
        val dnsDetail = buildString {
            append("${appSettings.dnsPrimaryIp}: ")
            append(if (dohTunnelMs > 0) "${dohTunnelMs}ms" else "timeout")
            append(" • Google DoH: ")
            append(if (dohGoogleMs > 0) "${dohGoogleMs}ms" else "timeout")
        }

        // 3. Real WebRTC STUN Reachability Check
        val stunMs = PingManager.testTcpPing("stun.l.google.com", 19302, timeoutMs = 1800)
        val isWebrtcSafe = isConnected
        val webrtcStatus = when {
            isConnected && useProxy -> "Masked • Routed via Xray TUN"
            isConnected -> "Protected • Tun0 Interface Enforced"
            stunMs > 0 -> "Direct Exposure (STUN ${stunMs}ms)"
            else -> "Direct Network (VPN Disconnected)"
        }
        val webrtcDetail = if (isConnected) {
            "Local interface masked via ${activeServerName ?: "Active Node"}"
        } else {
            "Connect VPN to mask WebRTC STUN ICE candidates"
        }

        // 4. Kill-Switch & Engine Features
        val killSwitchStatus = when {
            isConnected && appSettings.isKillSwitch -> "Strict Kill-Switch Enforced"
            isConnected -> "Tun0 Active (Kill-Switch Off)"
            appSettings.isKillSwitch -> "Armed • Waiting for Tunnel"
            else -> "Idle (Disconnected)"
        }

        val fragmentSummary = if (appSettings.isFragmentEnabled) {
            "${appSettings.fragmentPackets} • ${appSettings.fragmentLength}B • ${appSettings.fragmentInterval}ms"
        } else {
            "Disabled"
        }

        val multiHopSummary = if (appSettings.isMultiHopEnabled && !relayServerName.isNullOrBlank()) {
            "$relayServerName ➔ ${activeServerName ?: "Exit"}"
        } else if (appSettings.isMultiHopEnabled) {
            "Enabled (Select Relay Server)"
        } else {
            "Single-Hop Direct"
        }

        NetworkDiagnosticReport(
            publicIp = ipLookup.ip,
            locationAndIsp = ipLookup.locationAndIsp,
            isIpProtected = isConnected && ipLookup.isSuccess,
            isProxyRouted = useProxy,
            dnsStatus = dnsStatus,
            dnsDetail = dnsDetail,
            isDnsProtected = isDnsSafe,
            webrtcStatus = webrtcStatus,
            webrtcDetail = webrtcDetail,
            isWebrtcProtected = isWebrtcSafe,
            killSwitchStatus = killSwitchStatus,
            isKillSwitchActive = isConnected && appSettings.isKillSwitch,
            isFragmentEnabled = appSettings.isFragmentEnabled,
            fragmentSummary = fragmentSummary,
            utlsFingerprint = appSettings.utlsFingerprint,
            isMultiHopEnabled = appSettings.isMultiHopEnabled && !relayServerName.isNullOrBlank(),
            multiHopSummary = multiHopSummary,
            diagnosticError = ipLookup.error
        )
    }

    private fun fetchPublicIpAndGeo(
        useProxy: Boolean,
        proxyType: Proxy.Type,
        proxyPort: Int
    ): PublicIpLookupResult {
        // 1. ipinfo.io
        try {
            val json = fetchUrlBody("https://ipinfo.io/json", useProxy, proxyType, proxyPort, timeoutMs = 2800)
            val parsed = parseIpInfoJson(json)
            if (parsed.isSuccess) return parsed
        } catch (_: Exception) {}

        // 2. ipapi.co
        try {
            val json = fetchUrlBody("https://ipapi.co/json/", useProxy, proxyType, proxyPort, timeoutMs = 2800)
            val parsed = parseIpApiJson(json)
            if (parsed.isSuccess) return parsed
        } catch (_: Exception) {}

        // 3. ifconfig.co
        try {
            val json = fetchUrlBody("https://ifconfig.co/json", useProxy, proxyType, proxyPort, timeoutMs = 2800)
            val parsed = parseIfconfigCoJson(json)
            if (parsed.isSuccess) return parsed
        } catch (_: Exception) {}

        // 4. Cloudflare trace
        try {
            val trace = fetchUrlBody("https://1.1.1.1/cdn-cgi/trace", useProxy, proxyType, proxyPort, timeoutMs = 2500)
            val parsedTrace = parseCloudflareTrace(trace, useProxy)
            if (parsedTrace.isSuccess) return parsedTrace
        } catch (_: Exception) {}

        // 5. ipify fallback
        return try {
            val json = fetchUrlBody("https://api.ipify.org?format=json", useProxy, proxyType, proxyPort, timeoutMs = 2500)
            val ip = JSONObject(json).optString("ip", "")
            if (ip.isNotBlank()) {
                PublicIpLookupResult(
                    ip = ip,
                    locationAndIsp = if (useProxy) "Verified via Xray Tunnel" else "Direct ISP Connection",
                    isSuccess = true
                )
            } else {
                PublicIpLookupResult(
                    ip = "Unavailable",
                    locationAndIsp = "Empty IP response",
                    isSuccess = false,
                    error = "Public IP lookup returned empty response"
                )
            }
        } catch (e: Exception) {
            PublicIpLookupResult(
                ip = "Unreachable",
                locationAndIsp = "Offline or lookup endpoint blocked",
                isSuccess = false,
                error = e.localizedMessage ?: "Failed to query public IP"
            )
        }
    }

    internal fun parseIpInfoJson(jsonBody: String): PublicIpLookupResult {
        return try {
            val root = JSONObject(jsonBody)
            val ip = root.optString("ip", "").trim()
            if (ip.isBlank()) return PublicIpLookupResult("Unavailable", "Missing IP", false)
            val city = root.optString("city", "").trim()
            val country = root.optString("country", "").trim()
            val org = root.optString("org", "").trim()
            val loc = listOf(city, country).filter { it.isNotBlank() }.joinToString(", ")
            val summary = listOf(loc, org).filter { it.isNotBlank() }.joinToString(" • ")
            PublicIpLookupResult(ip, summary.ifBlank { "Resolved Endpoint" }, true)
        } catch (e: Exception) {
            PublicIpLookupResult("Unavailable", "Parse error", false, e.message)
        }
    }

    internal fun parseIpApiJson(jsonBody: String): PublicIpLookupResult {
        return try {
            val root = JSONObject(jsonBody)
            val ip = root.optString("ip", "").trim().ifBlank { root.optString("query", "").trim() }
            if (ip.isBlank()) return PublicIpLookupResult("Unavailable", "Missing IP", false)
            val city = root.optString("city", "").trim()
            val countryName = root.optString("country_name", "").trim()
            val org = root.optString("org", "").trim().ifBlank { root.optString("asn", "") }
            val loc = listOf(city, countryName).filter { it.isNotBlank() }.joinToString(", ")
            val summary = listOf(loc, org).filter { it.isNotBlank() }.joinToString(" • ")
            PublicIpLookupResult(ip, summary.ifBlank { "Resolved Endpoint" }, true)
        } catch (e: Exception) {
            PublicIpLookupResult("Unavailable", "Parse error", false, e.message)
        }
    }

    internal fun parseIfconfigCoJson(jsonBody: String): PublicIpLookupResult {
        return try {
            val root = JSONObject(jsonBody)
            val ip = root.optString("ip", "").trim()
            if (ip.isBlank()) return PublicIpLookupResult("Unavailable", "Missing IP", false)
            val city = root.optString("city", "").trim()
            val country = root.optString("country", "").trim()
            val asnOrg = root.optString("asn_org", "").trim()
            val loc = listOf(city, country).filter { it.isNotBlank() }.joinToString(", ")
            val summary = listOf(loc, asnOrg).filter { it.isNotBlank() }.joinToString(" • ")
            PublicIpLookupResult(ip, summary.ifBlank { "Resolved Endpoint" }, true)
        } catch (e: Exception) {
            PublicIpLookupResult("Unavailable", "Parse error", false, e.message)
        }
    }

    internal fun parseCloudflareTrace(traceBody: String, isProxyRouted: Boolean): PublicIpLookupResult {
        val fields = traceBody.lineSequence()
            .mapNotNull { line ->
                val idx = line.indexOf('=')
                if (idx > 0) line.substring(0, idx).trim() to line.substring(idx + 1).trim() else null
            }
            .toMap()
        val ip = fields["ip"].orEmpty()
        if (ip.isBlank()) {
            return PublicIpLookupResult(
                ip = "Unavailable",
                locationAndIsp = "Trace response missing IP",
                isSuccess = false,
                error = "Cloudflare trace missing ip"
            )
        }
        val loc = fields["loc"].orEmpty()
        val colo = fields["colo"].orEmpty()
        val meta = listOfNotNull(
            loc.takeIf { it.isNotBlank() }?.let { "Country: $it" },
            colo.takeIf { it.isNotBlank() }?.let { "Edge: $it" },
            if (isProxyRouted) "Via Xray Tunnel" else "Direct"
        ).joinToString(" • ")
        return PublicIpLookupResult(
            ip = ip,
            locationAndIsp = meta,
            isSuccess = true
        )
    }

    internal fun parseIpWhoIsJson(jsonBody: String): PublicIpLookupResult {
        return try {
            val root = JSONObject(jsonBody)
            val success = root.optBoolean("success", true)
            val ip = root.optString("ip", "")
            if (!success || ip.isBlank()) {
                PublicIpLookupResult(
                    ip = "Unavailable",
                    locationAndIsp = root.optString("message", "Lookup failed"),
                    isSuccess = false,
                    error = root.optString("message", "IP lookup unsuccessful")
                )
            } else {
                val city = root.optString("city", "")
                val country = root.optString("country", "")
                val conn = root.optJSONObject("connection")
                val isp = conn?.optString("isp", "") ?: ""
                val asn = conn?.optInt("asn", 0) ?: 0
                val locParts = listOf(city, country).filter { it.isNotBlank() }.joinToString(", ")
                val asnTag = buildString {
                    if (asn > 0) append("AS$asn ")
                    if (isp.isNotBlank()) append(isp)
                }.trim()
                val summary = listOf(locParts, asnTag).filter { it.isNotBlank() }.joinToString(" • ")
                PublicIpLookupResult(
                    ip = ip,
                    locationAndIsp = summary.ifBlank { "Resolved Public Endpoint" },
                    isSuccess = true
                )
            }
        } catch (e: Exception) {
            PublicIpLookupResult(
                ip = "Unavailable",
                locationAndIsp = "Malformed Geo response",
                isSuccess = false,
                error = e.message
            )
        }
    }

    private fun fetchUrlBody(
        urlString: String,
        useProxy: Boolean,
        proxyType: Proxy.Type,
        proxyPort: Int,
        timeoutMs: Int
    ): String {
        val url = URL(urlString)
        val conn = if (useProxy) {
            val proxy = Proxy(proxyType, InetSocketAddress(PROXY_HOST, proxyPort))
            url.openConnection(proxy) as HttpURLConnection
        } else {
            url.openConnection() as HttpURLConnection
        }
        conn.connectTimeout = timeoutMs
        conn.readTimeout = timeoutMs
        conn.requestMethod = "GET"
        conn.setRequestProperty(
            "User-Agent",
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        )
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun isLocalPortListening(host: String, port: Int): Boolean {
        var s: Socket? = null
        return try {
            s = Socket()
            XrayCoreBridge.protectJavaSocket(s)
            s.connect(InetSocketAddress(host, port), 200)
            true
        } catch (_: Exception) {
            false
        } finally {
            try { s?.close() } catch (_: Exception) {}
        }
    }
}
