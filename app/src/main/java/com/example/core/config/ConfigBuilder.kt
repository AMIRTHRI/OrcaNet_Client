package com.example.core.config

import android.net.Network
import android.os.Build
import com.example.data.parser.ShareLinkParser
import com.example.data.preferences.OrcaAppSettings
import com.example.data.preferences.RoutingPreference
import com.example.model.Profile
import com.example.model.ProtocolType
import com.example.model.SecurityType
import com.example.model.TransportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import java.net.InetAddress

enum class RouteDecision {
    DIRECT,
    PROXY,
    BLOCK
}

data class RouteEvaluationResult(
    val decision: RouteDecision,
    val matchedRule: String
)

object ConfigBuilder {

    private val BUILTIN_AD_DOMAINS = listOf(
        "domain:doubleclick.net",
        "domain:googlesyndication.com",
        "domain:googleadservices.com",
        "domain:adservice.google.com",
        "domain:app-measurement.com",
        "domain:pagead2.googlesyndication.com",
        "domain:criteo.com",
        "domain:outbrain.com",
        "domain:taboola.com"
    )

    private val COMMON_IRAN_DIRECT_DOMAINS = setOf(
        "snapp.ir", "digikala.com", "divar.ir", "aparat.com", "telewebion.com",
        "shaparak.ir", "bmi.ir", "mellatbank.ir", "torob.com", "irancell.ir",
        "mci.ir", "tci.ir", "rightel.ir", "filimo.com", "namava.ir",
        "rubika.ir", "bale.ai", "eitaa.com", "soroush-app.ir", "varzesh3.com",
        "farsnews.ir", "tasnimnews.com"
    )

    val PRIVATE_IPV4_CIDRS = listOf(
        "10.0.0.0/8",
        "172.16.0.0/12",
        "192.168.0.0/16",
        "127.0.0.0/8",
        "169.254.0.0/16",
        "100.64.0.0/10",
        "224.0.0.0/4"
    )
    val PRIVATE_IPV6_CIDRS = listOf(
        "::1/128",
        "fc00::/7",
        "fe80::/10",
        "ff00::/8"
    )
    val PRIVATE_IP_CIDRS = PRIVATE_IPV4_CIDRS + PRIVATE_IPV6_CIDRS

    internal fun classifyCustomRuleTokens(rawRules: Set<String>): Pair<List<String>, List<String>> {
        val domains = linkedSetOf<String>()
        val ips = linkedSetOf<String>()
        for (rawLine in rawRules) {
            for (token in rawLine.split(',', '\n', ';')) {
                val entry = token.trim()
                if (entry.isEmpty() || entry.startsWith("#") || entry.startsWith("//")) continue
                val lower = entry.lowercase()
                val cleanedEntry = when {
                    lower.startsWith("http://") || lower.startsWith("https://") -> {
                        val hostOnly = entry.substringAfter("://").substringBefore('/').substringBefore(':').trim()
                        if (hostOnly.isNotBlank()) "domain:$hostOnly" else continue
                    }
                    lower.startsWith("keyword:") || lower.startsWith("domain:") || lower.startsWith("full:") ||
                        lower.startsWith("regexp:") || lower.startsWith("geosite:") || lower.startsWith("ext:") -> {
                        val colonIdx = entry.indexOf(':')
                        val prefix = entry.substring(0, colonIdx).lowercase()
                        val value = entry.substring(colonIdx + 1).trim()
                        "$prefix:$value"
                    }
                    lower.startsWith("geoip:") -> {
                        val colonIdx = entry.indexOf(':')
                        "geoip:${entry.substring(colonIdx + 1).trim().lowercase()}"
                    }
                    entry.startsWith("*.") -> "domain:${entry.removePrefix("*.").trim()}"
                    isCidrOrIpLiteral(entry) -> entry
                    else -> "domain:$entry"
                }
                val isDomainPrefixed = cleanedEntry.startsWith("domain:") ||
                    cleanedEntry.startsWith("full:") ||
                    cleanedEntry.startsWith("keyword:") ||
                    cleanedEntry.startsWith("regexp:") ||
                    cleanedEntry.startsWith("geosite:") ||
                    cleanedEntry.startsWith("ext:")
                if (!isDomainPrefixed && (cleanedEntry.startsWith("geoip:") || isCidrOrIpLiteral(cleanedEntry))) {
                    ips.add(cleanedEntry)
                } else {
                    domains.add(cleanedEntry)
                }
            }
        }
        return domains.toList() to ips.toList()
    }

    internal fun isCidrOrIpLiteral(token: String): Boolean {
        val clean = token.trim()
        if (clean.contains('/')) {
            val base = clean.substringBefore('/').trim()
            val prefix = clean.substringAfter('/').trim().toIntOrNull() ?: return false
            if (!isIpLiteral(base)) return false
            return if (base.contains(':')) prefix in 0..128 else prefix in 0..32
        }
        return isIpLiteral(clean)
    }

    internal fun filterRuleTokensForGeoAvailability(
        tokens: List<String>,
        hasGeoAssets: Boolean
    ): List<String> {
        if (hasGeoAssets) return tokens
        return tokens.filterNot { token ->
            val lower = token.trim().lowercase()
            lower.startsWith("geoip:") || lower.startsWith("geosite:")
        }
    }

    fun evaluateTrafficRoute(
        target: String,
        settings: OrcaAppSettings,
        isUdp443: Boolean = false
    ): RouteEvaluationResult {
        val cleaned = stripIpBrackets(
            target.trim()
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore('/')
                .substringBefore(':')
        ).lowercase()

        if (isUdp443 && settings.blockQuic) {
            return RouteEvaluationResult(RouteDecision.BLOCK, "blockQuic (UDP:443)")
        }
        if (cleaned.isBlank()) {
            return RouteEvaluationResult(RouteDecision.PROXY, "Fallback Proxy")
        }

        val (blockDomains, blockIps) = classifyCustomRuleTokens(settings.customBlockRules)
        findMatchingRuleToken(cleaned, blockDomains + blockIps)?.let { matched ->
            return RouteEvaluationResult(RouteDecision.BLOCK, "Custom Block ($matched)")
        }

        val (proxyDomains, proxyIps) = classifyCustomRuleTokens(settings.customProxyRules)
        findMatchingRuleToken(cleaned, proxyDomains + proxyIps)?.let { matched ->
            return RouteEvaluationResult(RouteDecision.PROXY, "Custom Proxy ($matched)")
        }

        val (directDomains, directIps) = classifyCustomRuleTokens(settings.customDirectRules)
        findMatchingRuleToken(cleaned, directDomains + directIps)?.let { matched ->
            return RouteEvaluationResult(RouteDecision.DIRECT, "Custom Direct ($matched)")
        }

        if (settings.isAdBlockEnabled && isBuiltInAdTarget(cleaned)) {
            return RouteEvaluationResult(RouteDecision.BLOCK, "AdBlock Shield (geosite:category-ads-all)")
        }

        if (isPrivateOrLocalTarget(cleaned)) {
            return RouteEvaluationResult(RouteDecision.DIRECT, "Bypass LAN (RFC1918 / Private IP)")
        }

        return when (settings.routingPreference) {
            RoutingPreference.GLOBAL ->
                RouteEvaluationResult(RouteDecision.PROXY, "Mode: Global Proxy")
            RoutingPreference.BYPASS_LAN ->
                RouteEvaluationResult(RouteDecision.PROXY, "Mode: Bypass LAN -> Proxy")
            RoutingPreference.BYPASS_IRAN -> {
                if (isIranTarget(cleaned)) {
                    RouteEvaluationResult(RouteDecision.DIRECT, "Bypass Iran (.ir / geosite:category-ir)")
                } else {
                    RouteEvaluationResult(RouteDecision.PROXY, "Mode: Bypass Iran -> Proxy")
                }
            }
            RoutingPreference.CUSTOM ->
                RouteEvaluationResult(RouteDecision.PROXY, "Mode: Custom Fallback -> Proxy")
        }
    }

    private fun isBuiltInAdTarget(host: String): Boolean {
        return BUILTIN_AD_DOMAINS.any { token ->
            val dom = token.removePrefix("domain:")
            host == dom || host.endsWith(".$dom")
        }
    }

    private fun isPrivateOrLocalTarget(target: String): Boolean {
        if (isPrivateOrLocalHost(target)) return true
        if (isIpLiteral(target)) {
            return PRIVATE_IP_CIDRS.any { cidr -> ipv4MatchesCidr(target, cidr) }
        }
        return false
    }

    private fun isIranTarget(target: String): Boolean {
        if (!isIpLiteral(target)) {
            if (target == "ir" || target.endsWith(".ir")) return true
            return COMMON_IRAN_DIRECT_DOMAINS.any { dom -> target == dom || target.endsWith(".$dom") }
        }
        return false
    }

    private fun findMatchingRuleToken(target: String, tokens: List<String>): String? {
        for (token in tokens) {
            if (matchesRuleToken(target, token)) return token
        }
        return null
    }

    private fun matchesRuleToken(target: String, rawToken: String): Boolean {
        val token = rawToken.trim().lowercase()
        return when {
            token.startsWith("full:") -> target == token.removePrefix("full:")
            token.startsWith("domain:") -> {
                val dom = token.removePrefix("domain:")
                dom.isNotEmpty() && (target == dom || target.endsWith(".$dom"))
            }
            token.startsWith("keyword:") -> {
                val kw = token.removePrefix("keyword:")
                kw.isNotEmpty() && target.contains(kw)
            }
            token.startsWith("regexp:") -> {
                val pattern = rawToken.trim().substringAfter(':')
                runCatching { Regex(pattern, RegexOption.IGNORE_CASE).containsMatchIn(target) }.getOrDefault(false)
            }
            token == "geosite:category-ir" -> isIranTarget(target)
            token == "geosite:category-ads-all" -> isBuiltInAdTarget(target)
            token == "geoip:private" -> isPrivateOrLocalTarget(target)
            token == "geoip:ir" -> false
            token.contains('/') -> isIpLiteral(target) && ipv4MatchesCidr(target, token)
            isIpLiteral(token) -> target == token
            else -> target == token || target.endsWith(".$token")
        }
    }

    private fun ipv4MatchesCidr(ip: String, cidr: String): Boolean {
        val base = cidr.substringBefore('/').trim()
        val prefix = cidr.substringAfter('/').trim().toIntOrNull() ?: return false
        if (ip.contains(':') || base.contains(':')) return false
        if (prefix !in 0..32) return false
        val ipInt = parseIpv4ToInt(ip) ?: return false
        val baseInt = parseIpv4ToInt(base) ?: return false
        val mask = if (prefix == 0) 0 else (-1 shl (32 - prefix))
        return (ipInt and mask) == (baseInt and mask)
    }

    private fun parseIpv4ToInt(ip: String): Int? {
        val parts = ip.split('.')
        if (parts.size != 4) return null
        var acc = 0
        for (part in parts) {
            val octet = part.toIntOrNull() ?: return null
            if (octet !in 0..255) return null
            acc = (acc shl 8) or octet
        }
        return acc
    }

    /**
     * Pre-resolves domain names (on non-VPN / system DNS) into IP literals so Xray's `dns.hosts`
     * can connect directly to proxy & relay servers without circular DNS deadlocks on Android
     * (which lacks `/etc/resolv.conf`). Filters ISP-poisoned IPs (e.g. 10.10.34.x), prefers IPv4-only
     * whenever IPv4 addresses resolve (avoiding broken carrier IPv6 stalls), and falls back to
     * direct HTTPS JSON DNS (1.1.1.1 / 8.8.8.8) if system DNS is poisoned or fails.
     */
    suspend fun resolveServerHosts(
        vararg hosts: String?,
        network: Network? = null,
        timeoutMs: Long = 1800L
    ): Map<String, List<String>> =
        withContext(Dispatchers.IO) {
            val resolved = linkedMapOf<String, List<String>>()
            for (rawHost in hosts) {
                val host = stripIpBrackets(rawHost?.trim().orEmpty())
                if (host.isBlank() || isIpLiteral(host) || resolved.containsKey(host)) continue
                try {
                    val addresses = withTimeoutOrNull(timeoutMs) {
                        if (network != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            try {
                                network.getAllByName(host).toList()
                            } catch (_: Exception) {
                                InetAddress.getAllByName(host).toList()
                            }
                        } else {
                            InetAddress.getAllByName(host).toList()
                        }
                    }.orEmpty()

                    val cleanWithFamily = addresses
                        .mapNotNull { addr ->
                            val ip = addr.hostAddress?.trim()
                            if (ip.isNullOrEmpty() || isPoisonedOrInvalidResolution(ip, host)) null
                            else (addr is Inet4Address) to ip
                        }
                    val ipv4Ips = cleanWithFamily.filter { it.first }.map { it.second }.distinct()
                    val allIps = cleanWithFamily.sortedBy { if (it.first) 0 else 1 }.map { it.second }.distinct()
                    val preferredIps = if (ipv4Ips.isNotEmpty()) ipv4Ips else allIps

                    if (preferredIps.isNotEmpty()) {
                        resolved[host] = preferredIps
                    } else {
                        val dohIps = withTimeoutOrNull(1400L) {
                            resolveHostViaDirectDoh(host, network)
                        }.orEmpty()
                        if (dohIps.isNotEmpty()) {
                            resolved[host] = dohIps
                        }
                    }
                } catch (_: Exception) {
                    val dohIps = runCatching {
                        withTimeoutOrNull(1200L) { resolveHostViaDirectDoh(host, network) }
                    }.getOrNull().orEmpty()
                    if (dohIps.isNotEmpty()) {
                        resolved[host] = dohIps
                    }
                }
            }
            resolved
        }

    internal fun isPoisonedOrInvalidResolution(resolvedIp: String, originalHost: String): Boolean {
        val ip = stripIpBrackets(resolvedIp).lowercase()
        if (ip.isEmpty() || ip == "0.0.0.0" || ip == "::" || ip == "::1") return true
        // Iranian ISP DNS sinkhole prefix
        if (ip.startsWith("10.10.34.")) return true
        if (!isPrivateOrLocalHost(originalHost) && isPrivateOrLocalHost(ip)) return true
        return false
    }

    private fun resolveHostViaDirectDoh(host: String, network: Network?): List<String> {
        val encoded = java.net.URLEncoder.encode(host, "UTF-8")
        val endpoints = listOf(
            "https://1.1.1.1/dns-query?name=$encoded&type=A",
            "https://8.8.8.8/resolve?name=$encoded&type=A"
        )
        for (urlStr in endpoints) {
            var conn: java.net.HttpURLConnection? = null
            try {
                val url = java.net.URL(urlStr)
                conn = if (network != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    network.openConnection(url) as java.net.HttpURLConnection
                } else {
                    url.openConnection() as java.net.HttpURLConnection
                }
                conn.requestMethod = "GET"
                conn.setRequestProperty("Accept", "application/dns-json")
                conn.connectTimeout = 1000
                conn.readTimeout = 1000
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    val answers = json.optJSONArray("Answer") ?: continue
                    val ips = buildList {
                        for (i in 0 until answers.length()) {
                            val item = answers.optJSONObject(i) ?: continue
                            if (item.optInt("type", -1) == 1) {
                                val data = item.optString("data", "").trim()
                                if (data.isNotEmpty() && isIpLiteral(data) && !isPoisonedOrInvalidResolution(data, host)) {
                                    add(data)
                                }
                            }
                        }
                    }.distinct()
                    if (ips.isNotEmpty()) return ips
                }
            } catch (_: Exception) {
            } finally {
                try {
                    conn?.disconnect()
                } catch (_: Exception) {}
            }
        }
        return emptyList()
    }

    internal fun stripIpBrackets(host: String): String {
        val trimmed = host.trim()
        return if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
            trimmed.substring(1, trimmed.length - 1).trim()
        } else {
            trimmed
        }
    }

    internal fun formatHostForEndpoint(host: String): String {
        val bare = stripIpBrackets(host)
        return if (bare.contains(':')) "[$bare]" else bare
    }

    internal fun isIpLiteral(host: String): Boolean {
        val h = stripIpBrackets(host).substringBefore('%')
        if (h.isEmpty()) return false
        val ipv4Regex = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")
        if (ipv4Regex.matches(h)) return true
        return h.count { it == ':' } >= 2 &&
            h.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
    }

    internal fun isPrivateOrLocalHost(host: String): Boolean {
        val clean = stripIpBrackets(host).lowercase()
        if (clean.isEmpty()) return false
        if (clean == "localhost" || clean.endsWith(".local") || clean.endsWith(".localhost") || clean.endsWith(".internal")) {
            return true
        }
        if (clean == "::1" || clean.startsWith("fc") || clean.startsWith("fd") || clean.startsWith("fe80:")) {
            return true
        }
        val parts = clean.split('.')
        if (parts.size == 4) {
            val octets = parts.map { it.toIntOrNull() }
            if (octets.all { it != null && it in 0..255 }) {
                val a = octets[0]!!
                val b = octets[1]!!
                if (a == 10 || a == 127) return true
                if (a == 192 && b == 168) return true
                if (a == 172 && b in 16..31) return true
                if (a == 100 && b in 64..127) return true
            }
        }
        return false
    }

    internal fun extractVlessEncryption(profile: Profile): String {
        val fromUri = extractQueryParamFromRawLink(profile.rawShareLink, "encryption")
            ?.let { ShareLinkParser.decodePercentComponent(it) }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (fromUri != null && fromUri != "auto" && fromUri != "zero" && fromUri != "null") return fromUri

        val raw = profile.rawShareLink.trim()
        if (raw.startsWith("{")) {
            try {
                val root = JSONObject(raw)
                val enc = root.optJSONObject("settings")
                    ?.optJSONArray("vnext")
                    ?.optJSONObject(0)
                    ?.optJSONArray("users")
                    ?.optJSONObject(0)
                    ?.optString("encryption", "")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                if (enc != null && enc != "auto" && enc != "zero" && enc != "null") return enc
            } catch (_: Exception) {}
        }
        return "none"
    }

    internal fun sanitizeFingerprint(raw: String?): String {
        val fp = raw?.trim().orEmpty()
        return if (fp.equals("none", ignoreCase = true) || fp.equals("null", ignoreCase = true)) {
            ""
        } else {
            fp
        }
    }

    internal fun sanitizeVlessFlow(raw: String?): String {
        val flow = raw?.trim().orEmpty()
        if (flow.isEmpty()) return ""
        return when (flow.lowercase()) {
            "xtls-rprx-vision" -> "xtls-rprx-vision"
            "xtls-rprx-vision-udp443" -> "xtls-rprx-vision-udp443"
            else -> ""
        }
    }

    internal fun supportsTcpFragment(profile: Profile): Boolean {
        return profile.protocol != ProtocolType.HYSTERIA2 &&
            profile.protocol != ProtocolType.WIREGUARD &&
            profile.transport != TransportType.MKCP &&
            profile.transport != TransportType.QUIC
    }

    internal fun supportsMux(profile: Profile): Boolean {
        if (profile.protocol == ProtocolType.HYSTERIA2 ||
            profile.protocol == ProtocolType.WIREGUARD ||
            profile.protocol == ProtocolType.TUIC ||
            profile.protocol == ProtocolType.SOCKS
        ) {
            return false
        }
        if (profile.transport == TransportType.SPLIT_HTTP ||
            profile.transport == TransportType.HTTP2 ||
            profile.transport == TransportType.GRPC ||
            profile.transport == TransportType.MKCP ||
            profile.transport == TransportType.QUIC
        ) {
            return false
        }
        if (profile.protocol == ProtocolType.VLESS) {
            if (profile.security == SecurityType.REALITY) return false
            if (sanitizeVlessFlow(profile.flow).isNotEmpty()) return false
        }
        return true
    }

    /**
     * Builds a lean, inbound-free Xray configuration strictly for `Libv2ray.measureOutboundDelay`.
     * Contains ZERO `geoip:` / `geosite:` references so real-delay probes never fail on Geo asset
     * loading regardless of device state or routing mode.
     */
    fun buildDelayTestConfig(
        profile: Profile,
        settings: OrcaAppSettings = OrcaAppSettings(),
        relayProfile: Profile? = null,
        preResolvedHosts: Map<String, List<String>> = emptyMap(),
        allowFragment: Boolean = true
    ): String {
        val root = JSONObject()
        root.put("log", JSONObject().apply {
            put("loglevel", "warning")
        })
        root.put("policy", JSONObject().apply {
            put("levels", JSONObject().apply {
                put("8", JSONObject().apply {
                    put("handshake", 8)
                    put("connIdle", 60)
                    put("uplinkOnly", 2)
                    put("downlinkOnly", 5)
                })
            })
        })
        root.put("inbounds", JSONArray())

        val outbounds = JSONArray()
        val useMultiHop = settings.isMultiHopEnabled && relayProfile != null && relayProfile.id != profile.id
        val proxyCanFragment = allowFragment && settings.isFragmentEnabled && !useMultiHop && supportsTcpFragment(profile)
        val relayCanFragment = allowFragment && settings.isFragmentEnabled && useMultiHop && supportsTcpFragment(relayProfile)
        val emitFragmentOutbound = proxyCanFragment || relayCanFragment

        val proxyDialerTag = when {
            useMultiHop -> "relay"
            proxyCanFragment -> "fragment"
            else -> null
        }

        outbounds.put(
            buildXrayProxyOutbound(
                profile = profile,
                tag = "proxy",
                settings = settings,
                dialerProxyTag = proxyDialerTag
            )
        )

        if (useMultiHop) {
            outbounds.put(
                buildXrayProxyOutbound(
                    profile = relayProfile,
                    tag = "relay",
                    settings = settings,
                    dialerProxyTag = if (relayCanFragment) "fragment" else null
                )
            )
        }

        if (emitFragmentOutbound) {
            outbounds.put(JSONObject().apply {
                put("tag", "fragment")
                put("protocol", "freedom")
                put("settings", JSONObject().apply {
                    put("domainStrategy", "UseIP")
                    put("fragment", JSONObject().apply {
                        put("packets", settings.fragmentPackets.ifBlank { "tlshello" })
                        put("length", settings.fragmentLength.ifBlank { "100-200" })
                        put("interval", settings.fragmentInterval.ifBlank { "10-20" })
                    })
                })
            })
        }

        outbounds.put(JSONObject().apply {
            put("tag", "direct")
            put("protocol", "freedom")
            put("settings", JSONObject().apply {
                put("domainStrategy", "UseIP")
            })
        })
        outbounds.put(JSONObject().apply {
            put("tag", "block")
            put("protocol", "blackhole")
        })
        root.put("outbounds", outbounds)

        val serverDomainTargets = listOfNotNull(
            profile.serverAddress.trim().takeIf { it.isNotEmpty() && !isIpLiteral(it) },
            relayProfile?.serverAddress?.trim()?.takeIf { useMultiHop && it.isNotEmpty() && !isIpLiteral(it) }
        ).distinct()
        val unresolvedServerDomains = serverDomainTargets.filter { !preResolvedHosts.containsKey(it) }

        val routing = JSONObject().apply {
            put("domainStrategy", "AsIs")
            val rules = JSONArray()
            if (serverDomainTargets.isNotEmpty()) {
                rules.put(JSONObject().apply {
                    put("type", "field")
                    put("inboundTag", JSONArray().apply {
                        put("dns-module")
                        if (unresolvedServerDomains.isNotEmpty()) put("dns-bootstrap")
                    })
                    put("domain", JSONArray().apply {
                        serverDomainTargets.forEach { put("full:$it") }
                    })
                    put("outboundTag", "direct")
                })
            }
            if (unresolvedServerDomains.isNotEmpty()) {
                rules.put(JSONObject().apply {
                    put("type", "field")
                    put("inboundTag", JSONArray().put("dns-bootstrap"))
                    put("outboundTag", "direct")
                })
            }
            rules.put(JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().put("dns-module"))
                put("outboundTag", "proxy")
            })
            put("rules", rules)
        }
        root.put("routing", routing)

        val dns = JSONObject().apply {
            put("tag", "dns-module")
            put("queryStrategy", "UseIPv4")
            put("disableFallback", false)
            put("hosts", JSONObject().apply {
                put("dns.google", JSONArray().put("8.8.8.8").put("8.8.4.4"))
                put("cloudflare-dns.com", JSONArray().put("1.1.1.1").put("1.0.0.1"))
                put("one.one.one.one", JSONArray().put("1.1.1.1").put("1.0.0.1"))
                put("dns.adguard-dns.com", JSONArray().put("94.140.14.14").put("94.140.15.15"))
                put("dns.quad9.net", JSONArray().put("9.9.9.9").put("149.112.112.112"))
                for ((domain, ips) in preResolvedHosts) {
                    if (domain.isNotBlank() && ips.isNotEmpty()) {
                        put(domain, JSONArray(ips))
                    }
                }
            })
            put("servers", JSONArray().apply {
                if (unresolvedServerDomains.isNotEmpty()) {
                    put(JSONObject().apply {
                        put("address", settings.dnsPrimaryIp.ifBlank { "1.1.1.1" })
                        put("tag", "dns-bootstrap")
                        put("skipFallback", true)
                        put("domains", JSONArray().apply {
                            unresolvedServerDomains.forEach { put("full:$it") }
                        })
                    })
                }
                // Put DoH first so TCP-only CDN/WS/XHTTP nodes can resolve generate_204 even when UDP-53 relay is restricted
                if (settings.dnsDohUrl.startsWith("https://")) {
                    put(settings.dnsDohUrl)
                } else {
                    put("https://1.1.1.1/dns-query")
                }
                put("https://dns.google/dns-query")
                put(settings.dnsPrimaryIp.ifBlank { "1.1.1.1" })
                put("8.8.8.8")
            })
        }
        root.put("dns", dns)

        return root.toString(2)
    }

    /**
     * Builds a complete, valid Xray-core v26.11.9 JSON configuration from a Profile, AppSettings,
     * and an optional Relay Profile for Multi-Hop Proxy Chaining.
     *
     * When [includeTunInbound] is true, adds Xray's native "tun" inbound ("xray0") matching `xray.tun.fd`,
     * enabling full device-wide VPN packet tunneling without external tun2socks processes.
     */
    fun buildXrayConfig(
        profile: Profile,
        settings: OrcaAppSettings,
        relayProfile: Profile? = null,
        socksPort: Int = 10808,
        httpPort: Int = 10809,
        includeTunInbound: Boolean = false,
        includeLocalInbounds: Boolean = true,
        preResolvedHosts: Map<String, List<String>> = emptyMap(),
        hasGeoAssets: Boolean = true
    ): String {
        val root = JSONObject()

        // 1. Log & Stats / Policy (needed for real queryAllOutboundTrafficStats)
        root.put("log", JSONObject().apply {
            put("loglevel", "warning")
        })
        root.put("stats", JSONObject())
        root.put("policy", JSONObject().apply {
            put("levels", JSONObject().apply {
                put("8", JSONObject().apply {
                    put("handshake", if (settings.isGamingModeEnabled) 8 else 10)
                    put("connIdle", 300)
                    put("uplinkOnly", 2)
                    put("downlinkOnly", 5)
                })
            })
            put("system", JSONObject().apply {
                put("statsOutboundUplink", true)
                put("statsOutboundDownlink", true)
            })
        })

        // 2. Inbounds (Local SOCKS5, HTTP, and optional native TUN inbound)
        val inbounds = JSONArray()
        if (includeLocalInbounds) {
            inbounds.put(JSONObject().apply {
                put("tag", "socks-in")
                put("port", socksPort)
                put("listen", "127.0.0.1")
                put("protocol", "socks")
                put("settings", JSONObject().apply {
                    put("auth", "noauth")
                    put("udp", true)
                    put("userLevel", 8)
                })
                put("sniffing", JSONObject().apply {
                    put("enabled", true)
                    put("destOverride", JSONArray().apply {
                        put("http")
                        put("tls")
                        put("quic")
                    })
                    // Rewrite poisoned local DNS IPs to sniffed domain name
                    put("routeOnly", false)
                })
            })

            inbounds.put(JSONObject().apply {
                put("tag", "http-in")
                put("port", httpPort)
                put("listen", "127.0.0.1")
                put("protocol", "http")
                put("settings", JSONObject().apply {
                    put("allowTransparent", false)
                    put("userLevel", 8)
                })
                put("sniffing", JSONObject().apply {
                    put("enabled", true)
                    put("destOverride", JSONArray().apply {
                        put("http")
                        put("tls")
                        put("quic")
                    })
                    put("routeOnly", false)
                })
            })
        }

        if (includeTunInbound) {
            val tunMtu = if (profile.protocol == ProtocolType.WIREGUARD) {
                profile.mtu.coerceIn(1200, 1420)
            } else {
                1400
            }
            inbounds.put(JSONObject().apply {
                put("tag", "tun")
                put("protocol", "tun")
                put("settings", JSONObject().apply {
                    put("name", "xray0")
                    put("MTU", tunMtu)
                    put("userLevel", 8)
                })
                put("sniffing", JSONObject().apply {
                    put("enabled", true)
                    put("destOverride", JSONArray().apply {
                        put("http")
                        put("tls")
                        put("quic")
                    })
                    // Crucial: allow Xray to rewrite ISP-poisoned destination IPs via sniffed SNI/Host
                    put("routeOnly", false)
                })
            })
        }
        root.put("inbounds", inbounds)

        // 3. Outbounds (Main Proxy + Optional Multi-Hop Relay + Optional TCP Fragment Anti-DPI)
        val outbounds = JSONArray()
        val useMultiHop = settings.isMultiHopEnabled && relayProfile != null && relayProfile.id != profile.id
        val proxyCanFragment = settings.isFragmentEnabled && !useMultiHop && supportsTcpFragment(profile)
        val relayCanFragment = settings.isFragmentEnabled && useMultiHop && supportsTcpFragment(relayProfile)
        val emitFragmentOutbound = proxyCanFragment || relayCanFragment

        val proxyDialerTag = when {
            useMultiHop -> "relay"
            proxyCanFragment -> "fragment"
            else -> null
        }

        val proxyOutbound = buildXrayProxyOutbound(
            profile = profile,
            tag = "proxy",
            settings = settings,
            dialerProxyTag = proxyDialerTag,
            includeMux = true
        )
        outbounds.put(proxyOutbound)

        if (useMultiHop) {
            val relayDialerTag = if (relayCanFragment) "fragment" else null
            val relayOutbound = buildXrayProxyOutbound(
                profile = relayProfile,
                tag = "relay",
                settings = settings,
                dialerProxyTag = relayDialerTag,
                includeMux = false
            )
            outbounds.put(relayOutbound)
        }

        if (emitFragmentOutbound) {
            outbounds.put(JSONObject().apply {
                put("tag", "fragment")
                put("protocol", "freedom")
                put("settings", JSONObject().apply {
                    put("domainStrategy", "UseIP")
                    put("fragment", JSONObject().apply {
                        put("packets", settings.fragmentPackets.ifBlank { "tlshello" })
                        put("length", settings.fragmentLength.ifBlank { "100-200" })
                        put("interval", settings.fragmentInterval.ifBlank { "10-20" })
                    })
                })
                put("streamSettings", JSONObject().apply {
                    put("sockopt", JSONObject().apply {
                        put("domainStrategy", "UseIP")
                        put("tcpKeepAliveIdle", if (settings.isGamingModeEnabled) 30 else 100)
                        if (settings.isGamingModeEnabled) {
                            put("tcpKeepAliveInterval", 15)
                            put("tcpUserTimeout", 10000)
                        }
                    })
                })
            })
        }

        // Direct outbound with happyEyeballs for fast dual-stack resolution
        outbounds.put(JSONObject().apply {
            put("tag", "direct")
            put("protocol", "freedom")
            put("settings", JSONObject().apply {
                put("domainStrategy", "UseIP")
            })
            put("streamSettings", JSONObject().apply {
                put("sockopt", JSONObject().apply {
                    put("domainStrategy", "UseIP")
                    if (settings.isGamingModeEnabled) {
                        put("tcpKeepAliveIdle", 30)
                        put("tcpKeepAliveInterval", 15)
                    }
                    put("happyEyeballs", JSONObject().apply {
                        put("tryDelayMs", if (settings.isGamingModeEnabled) 150 else 250)
                        put("interleave", 2)
                    })
                })
            })
        })

        // Block outbound
        outbounds.put(JSONObject().apply {
            put("tag", "block")
            put("protocol", "blackhole")
            put("settings", JSONObject().apply {
                put("response", JSONObject().apply {
                    put("type", "http")
                })
            })
        })

        // DNS outbound
        outbounds.put(JSONObject().apply {
            put("tag", "dns-out")
            put("protocol", "dns")
        })
        root.put("outbounds", outbounds)

        // 4. Routing
        val routing = JSONObject()
        routing.put("domainStrategy", "IPIfNonMatch")
        val rules = JSONArray()

        // Intercept UDP/TCP port 53 from TUN and SOCKS into Xray DNS module
        rules.put(JSONObject().apply {
            put("type", "field")
            put("inboundTag", JSONArray().apply {
                put("socks-in")
                if (includeTunInbound) put("tun")
            })
            put("port", "53")
            put("outboundTag", "dns-out")
        })

        // Direct DNS queries for proxy/relay server hostnames to prevent circular DNS deadlock
        val serverDomainTargets = listOfNotNull(
            profile.serverAddress.trim().takeIf { it.isNotEmpty() && !isIpLiteral(it) },
            relayProfile?.serverAddress?.trim()?.takeIf { useMultiHop && it.isNotEmpty() && !isIpLiteral(it) }
        ).distinct()
        val unresolvedServerDomains = serverDomainTargets.filter { !preResolvedHosts.containsKey(it) }
        if (serverDomainTargets.isNotEmpty()) {
            rules.put(JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().apply {
                    put("dns-module")
                    if (unresolvedServerDomains.isNotEmpty()) put("dns-bootstrap")
                })
                put("domain", JSONArray().apply {
                    serverDomainTargets.forEach { put("full:$it") }
                })
                put("outboundTag", "direct")
            })
        }

        if (unresolvedServerDomains.isNotEmpty()) {
            rules.put(JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().put("dns-bootstrap"))
                put("outboundTag", "direct")
            })
        }

        if (settings.routingPreference == RoutingPreference.BYPASS_IRAN) {
            rules.put(JSONObject().apply {
                put("type", "field")
                put("inboundTag", JSONArray().put("dns-direct"))
                put("outboundTag", "direct")
            })
        }

        // Route Xray DNS module outbound queries (DoH / remote DNS) through active proxy tunnel
        rules.put(JSONObject().apply {
            put("type", "field")
            put("inboundTag", JSONArray().put("dns-module"))
            put("outboundTag", "proxy")
        })

        val privateIpJsonArray = JSONArray().apply {
            PRIVATE_IP_CIDRS.forEach { put(it) }
        }

        // Apply QUIC block and user-defined Custom Block / Proxy / Direct rules before mode rules
        val (rawBlockDomains, rawBlockIps) = classifyCustomRuleTokens(settings.customBlockRules)
        val (rawProxyDomains, rawProxyIps) = classifyCustomRuleTokens(settings.customProxyRules)
        val (rawDirectDomains, rawDirectIps) = classifyCustomRuleTokens(settings.customDirectRules)
        val customBlockDomains = filterRuleTokensForGeoAvailability(rawBlockDomains, hasGeoAssets)
        val customBlockIps = filterRuleTokensForGeoAvailability(rawBlockIps, hasGeoAssets)
        val customProxyDomains = filterRuleTokensForGeoAvailability(rawProxyDomains, hasGeoAssets)
        val customProxyIps = filterRuleTokensForGeoAvailability(rawProxyIps, hasGeoAssets)
        val customDirectDomains = filterRuleTokensForGeoAvailability(rawDirectDomains, hasGeoAssets)
        val customDirectIps = filterRuleTokensForGeoAvailability(rawDirectIps, hasGeoAssets)

        if (settings.blockQuic) {
            rules.put(JSONObject().apply {
                put("type", "field")
                put("network", "udp")
                put("port", "443")
                put("outboundTag", "block")
            })
        }

        if (customBlockDomains.isNotEmpty()) {
            rules.put(JSONObject().apply {
                put("type", "field")
                put("domain", JSONArray(customBlockDomains))
                put("outboundTag", "block")
            })
        }
        if (customBlockIps.isNotEmpty()) {
            rules.put(JSONObject().apply {
                put("type", "field")
                put("ip", JSONArray(customBlockIps))
                put("outboundTag", "block")
            })
        }

        if (customProxyDomains.isNotEmpty()) {
            rules.put(JSONObject().apply {
                put("type", "field")
                put("domain", JSONArray(customProxyDomains))
                put("outboundTag", "proxy")
            })
        }
        if (customProxyIps.isNotEmpty()) {
            rules.put(JSONObject().apply {
                put("type", "field")
                put("ip", JSONArray(customProxyIps))
                put("outboundTag", "proxy")
            })
        }

        if (customDirectDomains.isNotEmpty()) {
            rules.put(JSONObject().apply {
                put("type", "field")
                put("domain", JSONArray(customDirectDomains))
                put("outboundTag", "direct")
            })
        }
        if (customDirectIps.isNotEmpty()) {
            rules.put(JSONObject().apply {
                put("type", "field")
                put("ip", JSONArray(customDirectIps))
                put("outboundTag", "direct")
            })
        }

        if (settings.isAdBlockEnabled) {
            val adDomains = JSONArray().apply {
                if (hasGeoAssets) put("geosite:category-ads-all")
                BUILTIN_AD_DOMAINS.forEach { put(it) }
            }
            rules.put(JSONObject().apply {
                put("type", "field")
                put("domain", adDomains)
                put("outboundTag", "block")
            })
        }

        when (settings.routingPreference) {
            RoutingPreference.GLOBAL -> {
                rules.put(JSONObject().apply {
                    put("type", "field")
                    put("ip", privateIpJsonArray)
                    put("outboundTag", "direct")
                })
            }
            RoutingPreference.BYPASS_LAN -> {
                rules.put(JSONObject().apply {
                    put("type", "field")
                    put("ip", privateIpJsonArray)
                    put("outboundTag", "direct")
                })
            }
            RoutingPreference.BYPASS_IRAN -> {
                val iranIps = JSONArray().apply {
                    PRIVATE_IP_CIDRS.forEach { put(it) }
                    if (hasGeoAssets) put("geoip:ir")
                }
                rules.put(JSONObject().apply {
                    put("type", "field")
                    put("ip", iranIps)
                    put("outboundTag", "direct")
                })
                rules.put(JSONObject().apply {
                    put("type", "field")
                    put("domain", JSONArray().apply {
                        if (hasGeoAssets) put("geosite:category-ir")
                        put("domain:ir")
                    })
                    put("outboundTag", "direct")
                })
            }
            RoutingPreference.CUSTOM -> {
                rules.put(JSONObject().apply {
                    put("type", "field")
                    put("ip", privateIpJsonArray)
                    put("outboundTag", "direct")
                })
            }
        }

        // Fallback rule: route all remaining TCP/UDP traffic to proxy outbound
        rules.put(JSONObject().apply {
            put("type", "field")
            put("network", "tcp,udp")
            put("outboundTag", "proxy")
        })

        routing.put("rules", rules)
        root.put("routing", routing)

        // 5. DNS settings with bootstrap hosts & user-selected DNS provider
        val dns = JSONObject()
        dns.put("tag", "dns-module")
        dns.put("queryStrategy", "UseIPv4")
        dns.put("disableFallback", false)

        val hosts = JSONObject().apply {
            put("dns.google", JSONArray().put("8.8.8.8").put("8.8.4.4"))
            put("cloudflare-dns.com", JSONArray().put("1.1.1.1").put("1.0.0.1"))
            put("one.one.one.one", JSONArray().put("1.1.1.1").put("1.0.0.1"))
            put("dns.adguard-dns.com", JSONArray().put("94.140.14.14").put("94.140.15.15"))
            put("dns.quad9.net", JSONArray().put("9.9.9.9").put("149.112.112.112"))
            for ((domain, ips) in preResolvedHosts) {
                if (domain.isNotBlank() && ips.isNotEmpty()) {
                    put(domain, JSONArray(ips))
                }
            }
        }
        dns.put("hosts", hosts)

        val dnsServers = JSONArray().apply {
            if (settings.dnsDohUrl.isNotBlank()) {
                put(settings.dnsDohUrl)
            }
            if (settings.dnsPrimaryIp.isNotBlank() && settings.dnsPrimaryIp != settings.dnsDohUrl) {
                put(settings.dnsPrimaryIp)
            }
            if (unresolvedServerDomains.isNotEmpty()) {
                put(JSONObject().apply {
                    put("address", settings.dnsPrimaryIp.ifBlank { "1.1.1.1" })
                    put("tag", "dns-bootstrap")
                    put("skipFallback", true)
                    put("domains", JSONArray().apply {
                        unresolvedServerDomains.forEach { put("full:$it") }
                    })
                })
            }
            if (settings.routingPreference == RoutingPreference.BYPASS_IRAN) {
                put(JSONObject().apply {
                    put("address", "78.157.42.100")
                    put("tag", "dns-direct")
                    put("skipFallback", false)
                    put("domains", JSONArray().apply {
                        if (hasGeoAssets) put("geosite:category-ir")
                        put("domain:ir")
                        customDirectDomains.forEach { put(it) }
                    })
                })
            }
            put("https://dns.google/dns-query")
            put("tcp://1.1.1.1")
            if (settings.dnsPrimaryIp != "1.1.1.1") put("1.1.1.1")
            if (settings.dnsPrimaryIp != "8.8.8.8") put("8.8.8.8")
        }
        dns.put("servers", dnsServers)
        root.put("dns", dns)

        return root.toString(2)
    }

    private fun buildXrayProxyOutbound(
        profile: Profile,
        tag: String = "proxy",
        settings: OrcaAppSettings = OrcaAppSettings(),
        dialerProxyTag: String? = null,
        includeMux: Boolean = false
    ): JSONObject {
        val outbound = JSONObject()
        outbound.put("tag", tag)

        val serverAddress = stripIpBrackets(profile.serverAddress)
        val effectiveFlow = if (
            profile.protocol == ProtocolType.VLESS &&
            profile.transport == TransportType.TCP &&
            (profile.security == SecurityType.TLS || profile.security == SecurityType.XTLS || profile.security == SecurityType.REALITY)
        ) {
            sanitizeVlessFlow(profile.flow)
        } else {
            ""
        }
        val vlessEncryption = extractVlessEncryption(profile)

        when (profile.protocol) {
            ProtocolType.VLESS -> {
                outbound.put("protocol", "vless")
                val vnext = JSONArray()
                vnext.put(JSONObject().apply {
                    put("address", serverAddress)
                    put("port", profile.serverPort)
                    val users = JSONArray()
                    users.put(JSONObject().apply {
                        put("id", profile.uuid.trim())
                        put("encryption", vlessEncryption)
                        put("level", 8)
                        if (effectiveFlow.isNotEmpty()) {
                            put("flow", effectiveFlow)
                        }
                    })
                    put("users", users)
                })
                outbound.put("settings", JSONObject().apply {
                    put("vnext", vnext)
                })
            }
            ProtocolType.VMESS -> {
                outbound.put("protocol", "vmess")
                val vnext = JSONArray()
                vnext.put(JSONObject().apply {
                    put("address", serverAddress)
                    put("port", profile.serverPort)
                    val users = JSONArray()
                    users.put(JSONObject().apply {
                        put("id", profile.uuid.trim())
                        put("level", 8)
                        put("security", if (profile.cipherMethod.isNotEmpty()) profile.cipherMethod else "auto")
                    })
                    put("users", users)
                })
                outbound.put("settings", JSONObject().apply {
                    put("vnext", vnext)
                })
            }
            ProtocolType.TROJAN -> {
                outbound.put("protocol", "trojan")
                val servers = JSONArray()
                servers.put(JSONObject().apply {
                    put("address", serverAddress)
                    put("port", profile.serverPort)
                    put("password", profile.password)
                    put("level", 8)
                })
                outbound.put("settings", JSONObject().apply {
                    put("servers", servers)
                })
            }
            ProtocolType.SHADOWSOCKS -> {
                outbound.put("protocol", "shadowsocks")
                val servers = JSONArray()
                servers.put(JSONObject().apply {
                    put("address", serverAddress)
                    put("port", profile.serverPort)
                    put("method", profile.cipherMethod.ifBlank { "chacha20-ietf-poly1305" })
                    put("password", profile.password)
                    put("level", 8)
                })
                outbound.put("settings", JSONObject().apply {
                    put("servers", servers)
                })
            }
            ProtocolType.SOCKS -> {
                outbound.put("protocol", "socks")
                val servers = JSONArray()
                servers.put(JSONObject().apply {
                    put("address", profile.serverAddress.trim())
                    put("port", profile.serverPort)
                    if (profile.password.isNotEmpty() || profile.uuid.isNotEmpty()) {
                        val users = JSONArray().put(JSONObject().apply {
                            put("user", profile.uuid)
                            put("pass", profile.password)
                        })
                        put("users", users)
                    }
                })
                outbound.put("settings", JSONObject().apply {
                    put("servers", servers)
                })
            }
            ProtocolType.HYSTERIA2 -> {
                // Native Hysteria v2 support in Xray-core v26.11.9
                outbound.put("protocol", "hysteria")
                outbound.put("settings", JSONObject().apply {
                    put("version", 2)
                    put("address", serverAddress)
                    put("port", profile.serverPort)
                })
            }
            ProtocolType.WIREGUARD -> {
                // Native WireGuard support in Xray-core v26.11.9
                outbound.put("protocol", "wireguard")
                outbound.put("settings", JSONObject().apply {
                    put("noKernelTun", true)
                    put("secretKey", profile.privateKey.trim())
                    put("address", JSONArray().apply {
                        val addrs = profile.localAddress
                            .split(",")
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .ifEmpty { listOf("10.0.0.2/32") }
                        addrs.forEach { put(it) }
                    })
                    put("mtu", profile.mtu.coerceIn(1200, 1500))
                    put("peers", JSONArray().put(JSONObject().apply {
                        put("publicKey", profile.peerPublicKey.trim())
                        put("endpoint", "${formatHostForEndpoint(serverAddress)}:${profile.serverPort}")
                        if (profile.reserved.isNotEmpty()) {
                            put("reserved", JSONArray(profile.reserved))
                        }
                    }))
                })
                if (!dialerProxyTag.isNullOrBlank()) {
                    outbound.put("streamSettings", JSONObject().apply {
                        put("sockopt", JSONObject().apply {
                            put("dialerProxy", dialerProxyTag)
                        })
                    })
                }
                return outbound
            }
            else -> {
                outbound.put("protocol", "freedom")
            }
        }

        // Stream Settings
        val streamSettings = JSONObject()
        val networkStr = when {
            profile.protocol == ProtocolType.HYSTERIA2 -> "hysteria"
            profile.transport == TransportType.WS -> "ws"
            profile.transport == TransportType.GRPC -> "grpc"
            profile.transport == TransportType.HTTP_UPGRADE -> "httpupgrade"
            profile.transport == TransportType.SPLIT_HTTP -> "splithttp"
            // Xray-core v26+ removed legacy h2 and quic transports; fall back cleanly to splithttp/tcp
            profile.transport == TransportType.HTTP2 -> "splithttp"
            profile.transport == TransportType.MKCP -> "kcp"
            profile.transport == TransportType.QUIC -> "tcp"
            else -> "tcp"
        }
        streamSettings.put("network", networkStr)

        val secStr = when {
            profile.protocol == ProtocolType.HYSTERIA2 -> "tls"
            profile.security == SecurityType.REALITY -> "reality"
            profile.security == SecurityType.TLS || profile.security == SecurityType.XTLS -> "tls"
            else -> "none"
        }
        streamSettings.put("security", secStr)

        // Effective uTLS fingerprint ("none" is normalized to empty; REALITY always keeps a browser fingerprint)
        val cleanProfileFp = sanitizeFingerprint(profile.fingerprint)
        val cleanSettingsFp = sanitizeFingerprint(settings.utlsFingerprint)
        val effectiveFingerprint = when {
            cleanProfileFp.isNotEmpty() -> cleanProfileFp
            cleanSettingsFp.isNotEmpty() -> cleanSettingsFp
            secStr == "reality" -> "chrome"
            else -> ""
        }

        val candidateSni = profile.sni.ifBlank { profile.host }.trim()
        val resolvedSni = if (candidateSni.isNotEmpty() && !isIpLiteral(candidateSni)) {
            candidateSni
        } else if (!isIpLiteral(serverAddress)) {
            serverAddress
        } else {
            ""
        }

        val echConfig = extractExtraParam(profile.rawShareLink, "ech", "echConfigList")
        val pqvVerify = extractExtraParam(profile.rawShareLink, "pqv", "mldsa65Verify")

        // TLS Settings
        if (secStr == "tls") {
            streamSettings.put("tlsSettings", JSONObject().apply {
                if (resolvedSni.isNotEmpty()) put("serverName", resolvedSni)
                if (effectiveFingerprint.isNotEmpty() && profile.protocol != ProtocolType.HYSTERIA2) {
                    put("fingerprint", effectiveFingerprint)
                }
                val alpn = when {
                    profile.alpn.isNotEmpty() -> profile.alpn
                    profile.protocol == ProtocolType.HYSTERIA2 -> listOf("h3")
                    profile.transport == TransportType.WS || profile.transport == TransportType.HTTP_UPGRADE -> listOf("http/1.1")
                    profile.transport == TransportType.SPLIT_HTTP || profile.transport == TransportType.HTTP2 -> listOf("h2", "http/1.1")
                    profile.transport == TransportType.GRPC -> listOf("h2")
                    // Do NOT force ALPN on plain TCP+TLS: servers without h2/http1.1 negotiation reset connections or route into HTTP fallback
                    else -> emptyList()
                }
                if (alpn.isNotEmpty()) put("alpn", JSONArray(alpn))
                if (profile.allowInsecure) put("allowInsecure", true)
                if (!echConfig.isNullOrBlank()) put("echConfigList", echConfig)
            })
        }

        // REALITY Settings
        if (secStr == "reality") {
            streamSettings.put("realitySettings", JSONObject().apply {
                put("show", false)
                if (resolvedSni.isNotEmpty()) put("serverName", resolvedSni)
                if (effectiveFingerprint.isNotEmpty()) put("fingerprint", effectiveFingerprint)
                if (profile.publicKey.isNotEmpty()) put("publicKey", profile.publicKey.trim())
                if (profile.shortId.isNotEmpty()) put("shortId", profile.shortId.trim())
                if (profile.spiderX.isNotEmpty()) put("spiderX", profile.spiderX.trim())
                if (!pqvVerify.isNullOrBlank()) put("mldsa65Verify", pqvVerify)
            })
        }

        val transportHost = if (profile.security == SecurityType.REALITY) {
            // In REALITY, sni is the camouflage TLS target, NOT the proxy HTTP/WS/XHTTP Host header
            profile.host.trim()
        } else {
            profile.host.ifBlank { profile.sni }
                .ifBlank { if (!isIpLiteral(serverAddress)) serverAddress else "" }
                .trim()
        }

        // Transport Specifics
        if (profile.protocol == ProtocolType.HYSTERIA2) {
            streamSettings.put("hysteriaSettings", JSONObject().apply {
                put("version", 2)
                put("auth", profile.password)
            })
            val salamanderPass = extractQueryParamFromRawLink(profile.rawShareLink, "obfs-password")
                ?.let { ShareLinkParser.decodePercentComponent(it) }
            val obfsType = extractQueryParamFromRawLink(profile.rawShareLink, "obfs")
            if (obfsType.equals("salamander", ignoreCase = true) && !salamanderPass.isNullOrBlank()) {
                streamSettings.put("finalmask", JSONObject().apply {
                    put("udp", JSONArray().put(JSONObject().apply {
                        put("type", "salamander")
                        put("settings", JSONObject().apply {
                            put("password", salamanderPass)
                        })
                    }))
                })
            }
        } else {
            when (profile.transport) {
                TransportType.TCP -> {
                    if (isTcpHttpObfuscation(profile)) {
                        streamSettings.put("tcpSettings", JSONObject().apply {
                            put("header", JSONObject().apply {
                                put("type", "http")
                                put("request", JSONObject().apply {
                                    put("version", "1.1")
                                    put("method", "GET")
                                    put("path", JSONArray().apply {
                                        val paths = profile.path
                                            .split(",")
                                            .map { it.trim() }
                                            .filter { it.isNotEmpty() }
                                            .ifEmpty { listOf("/") }
                                        paths.forEach { put(it) }
                                    })
                                    val hostHeaders = profile.host
                                        .split(",")
                                        .map { it.trim() }
                                        .filter { it.isNotEmpty() }
                                    if (hostHeaders.isNotEmpty()) {
                                        put("headers", JSONObject().apply {
                                            put("Host", JSONArray(hostHeaders))
                                        })
                                    }
                                })
                            })
                        })
                    }
                }
                TransportType.WS -> {
                    val wsPath = normalizeTransportPath(profile.path).ifBlank { "/" }
                    streamSettings.put("wsSettings", JSONObject().apply {
                        put("path", wsPath)
                        if (transportHost.isNotEmpty()) {
                            put("headers", JSONObject().apply {
                                put("Host", transportHost)
                            })
                        }
                    })
                }
                TransportType.GRPC -> {
                    val grpcMode = extractExtraParam(profile.rawShareLink, "mode", "multiMode")
                    val authority = extractQueryParamFromRawLink(profile.rawShareLink, "authority")
                        ?.let { ShareLinkParser.decodePercentComponent(it) }?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?: profile.host.trim().takeIf { it.isNotEmpty() }
                    val svc = profile.serviceName.ifBlank { profile.path.trimStart('/') }.trim()
                    val isMultiMode = grpcMode.equals("multi", ignoreCase = true) ||
                        grpcMode.equals("true", ignoreCase = true) ||
                        profile.kcpHeaderType.equals("multi", ignoreCase = true)
                    streamSettings.put("grpcSettings", JSONObject().apply {
                        if (svc.isNotEmpty()) put("serviceName", svc)
                        put("multiMode", isMultiMode)
                        if (!authority.isNullOrEmpty()) put("authority", authority)
                    })
                }
                TransportType.HTTP_UPGRADE -> {
                    val huPath = normalizeTransportPath(profile.path).ifBlank { "/" }
                    streamSettings.put("httpupgradeSettings", JSONObject().apply {
                        put("path", huPath)
                        if (transportHost.isNotEmpty()) put("host", transportHost)
                    })
                }
                TransportType.SPLIT_HTTP, TransportType.HTTP2 -> {
                    val shPath = normalizeTransportPath(profile.path).ifBlank { "/" }
                    val shMode = extractSplitHttpMode(profile.rawShareLink)
                    val shExtraObj = extractSplitHttpExtra(profile.rawShareLink)
                    streamSettings.put("splithttpSettings", JSONObject().apply {
                        put("path", shPath)
                        if (transportHost.isNotEmpty()) put("host", transportHost)
                        if (!shMode.isNullOrBlank()) put("mode", shMode)
                        if (shExtraObj != null) put("extra", shExtraObj)
                    })
                }
                TransportType.MKCP -> {
                    streamSettings.put("kcpSettings", JSONObject().apply {
                        put("header", JSONObject().apply {
                            put("type", profile.kcpHeaderType.ifBlank { "none" })
                        })
                        if (profile.kcpSeed.isNotEmpty()) {
                            put("seed", profile.kcpSeed)
                        }
                    })
                }
                else -> {}
            }
        }

        // Sockopt (UseIPv4 avoids broken mobile carrier IPv6 stalls unless server address is IPv6 literal)
        val isIpv6Server = serverAddress.contains(':')
        streamSettings.put("sockopt", JSONObject().apply {
            if (!dialerProxyTag.isNullOrBlank()) {
                put("dialerProxy", dialerProxyTag)
            } else {
                put("domainStrategy", if (isIpv6Server) "UseIP" else "UseIPv4")
                if (supportsTcpFragment(profile)) {
                    put("tcpKeepAliveIdle", if (settings.isGamingModeEnabled) 30 else 100)
                    if (settings.isGamingModeEnabled) {
                        put("tcpKeepAliveInterval", 15)
                        put("tcpUserTimeout", 10000)
                    }
                }
            }
        })

        outbound.put("streamSettings", streamSettings)

        if (includeMux && tag == "proxy" && settings.isMuxEnabled && supportsMux(profile)) {
            outbound.put("mux", JSONObject().apply {
                put("enabled", true)
                put("concurrency", settings.muxConcurrency.coerceIn(1, 32))
                put("xudpConcurrency", 16)
                put("xudpProxyUDP443", "reject")
            })
        }

        return outbound
    }

    private fun extractExtraParam(rawLink: String, queryKey: String, jsonKey: String): String? {
        extractQueryParamFromRawLink(rawLink, queryKey)
            ?.let { ShareLinkParser.decodePercentComponent(it) }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { return it }
        val trimmed = rawLink.trim()
        if (trimmed.startsWith("{")) {
            return runCatching {
                val stream = JSONObject(trimmed).optJSONObject("streamSettings") ?: return null
                stream.optJSONObject("tlsSettings")?.optString(jsonKey, "")?.trim()?.takeIf { it.isNotEmpty() }
                    ?: stream.optJSONObject("realitySettings")?.optString(jsonKey, "")?.trim()?.takeIf { it.isNotEmpty() }
                    ?: stream.optJSONObject("grpcSettings")?.opt(jsonKey)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
            }.getOrNull()
        }
        return null
    }

    private fun extractSplitHttpMode(rawLink: String): String? {
        extractQueryParamFromRawLink(rawLink, "mode")
            ?.let { ShareLinkParser.decodePercentComponent(it) }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { return it }
        val trimmed = rawLink.trim()
        if (trimmed.startsWith("{")) {
            return runCatching {
                val stream = JSONObject(trimmed).optJSONObject("streamSettings") ?: return null
                val sh = stream.optJSONObject("splithttpSettings") ?: stream.optJSONObject("xhttpSettings")
                sh?.optString("mode", "")?.trim()?.takeIf { it.isNotEmpty() }
            }.getOrNull()
        }
        return null
    }

    private fun extractSplitHttpExtra(rawLink: String): JSONObject? {
        extractQueryParamFromRawLink(rawLink, "extra")
            ?.let { ShareLinkParser.decodePercentComponent(it) }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { raw ->
                runCatching { return JSONObject(raw) }
            }
        val trimmed = rawLink.trim()
        if (trimmed.startsWith("{")) {
            return runCatching {
                val stream = JSONObject(trimmed).optJSONObject("streamSettings") ?: return null
                val sh = stream.optJSONObject("splithttpSettings") ?: stream.optJSONObject("xhttpSettings")
                sh?.optJSONObject("extra")
            }.getOrNull()
        }
        return null
    }

    private fun normalizeTransportPath(rawPath: String): String {
        val trimmed = rawPath.trim()
        if (trimmed.isEmpty()) return ""
        return if (trimmed.startsWith("/")) trimmed else "/$trimmed"
    }

    private fun isTcpHttpObfuscation(profile: Profile): Boolean {
        val raw = profile.rawShareLink.trim()
        if (raw.isBlank()) return false
        val headerType = extractQueryParamFromRawLink(raw, "headerType")
        if (headerType.equals("http", ignoreCase = true)) return true
        if (raw.startsWith("vmess://", ignoreCase = true)) {
            val encoded = raw.substringAfter("://").substringBefore("#").substringBefore("?").trim()
            val decoded = ShareLinkParser.decodeBase64Safe(encoded) ?: return false
            return try {
                JSONObject(decoded).optString("type", "").equals("http", ignoreCase = true)
            } catch (_: Exception) {
                false
            }
        }
        return false
    }

    private fun extractQueryParamFromRawLink(rawLink: String, key: String): String? {
        if (rawLink.isBlank() || !rawLink.contains("?")) return null
        val query = rawLink.substringAfter("?").substringBefore("#")
        for (pair in query.split("&")) {
            val eq = pair.indexOf('=')
            if (eq > 0 && pair.substring(0, eq).trim().equals(key, ignoreCase = true)) {
                return pair.substring(eq + 1).trim()
            }
        }
        return null
    }

    /**
     * Builds a complete, valid sing-box JSON configuration from a Profile and AppSettings.
     */
    fun buildSingBoxConfig(
        profile: Profile,
        settings: OrcaAppSettings,
        relayProfile: Profile? = null,
        socksPort: Int = 10808
    ): String {
        val root = JSONObject()

        root.put("log", JSONObject().apply {
            put("level", "warn")
        })

        val inbounds = JSONArray()
        inbounds.put(JSONObject().apply {
            put("type", "mixed")
            put("tag", "mixed-in")
            put("listen", "127.0.0.1")
            put("listen_port", socksPort)
            put("sniff", true)
        })
        root.put("inbounds", inbounds)

        val outbounds = JSONArray()
        val useMultiHop = settings.isMultiHopEnabled && relayProfile != null && relayProfile.id != profile.id

        val proxy = buildSingBoxOutbound(
            profile = profile,
            tag = "proxy",
            settings = settings,
            detourTag = if (useMultiHop) "relay" else null
        )
        outbounds.put(proxy)

        if (useMultiHop) {
            outbounds.put(
                buildSingBoxOutbound(
                    profile = relayProfile,
                    tag = "relay",
                    settings = settings,
                    detourTag = null
                )
            )
        }

        outbounds.put(JSONObject().apply {
            put("type", "direct")
            put("tag", "direct")
        })

        outbounds.put(JSONObject().apply {
            put("type", "block")
            put("tag", "block")
        })

        outbounds.put(JSONObject().apply {
            put("type", "dns")
            put("tag", "dns-out")
        })
        root.put("outbounds", outbounds)

        val route = JSONObject()
        val rules = JSONArray()
        rules.put(JSONObject().apply {
            put("protocol", "dns")
            put("outbound", "dns-out")
        })

        if (settings.routingPreference == RoutingPreference.BYPASS_IRAN) {
            rules.put(JSONObject().apply {
                put("geoip", JSONArray().put("ir").put("private"))
                put("outbound", "direct")
            })
            rules.put(JSONObject().apply {
                put("geosite", JSONArray().put("category-ir").put("ir"))
                put("outbound", "direct")
            })
        } else if (settings.routingPreference == RoutingPreference.BYPASS_LAN) {
            rules.put(JSONObject().apply {
                put("geoip", JSONArray().put("private"))
                put("outbound", "direct")
            })
        }
        route.put("rules", rules)
        route.put("auto_detect_interface", true)
        root.put("route", route)

        return root.toString(2)
    }

    private fun buildSingBoxOutbound(
        profile: Profile,
        tag: String,
        settings: OrcaAppSettings,
        detourTag: String?
    ): JSONObject {
        return JSONObject().apply {
            put("tag", tag)
            if (!detourTag.isNullOrBlank()) {
                put("detour", detourTag)
            }
            when (profile.protocol) {
                ProtocolType.VLESS -> {
                    put("type", "vless")
                    put("server", profile.serverAddress)
                    put("server_port", profile.serverPort)
                    put("uuid", profile.uuid)
                    if (profile.flow.isNotEmpty()) put("flow", profile.flow)
                }
                ProtocolType.VMESS -> {
                    put("type", "vmess")
                    put("server", profile.serverAddress)
                    put("server_port", profile.serverPort)
                    put("uuid", profile.uuid)
                    put("alter_id", profile.alterId)
                    put("security", if (profile.cipherMethod.isNotEmpty()) profile.cipherMethod else "auto")
                }
                ProtocolType.TROJAN -> {
                    put("type", "trojan")
                    put("server", profile.serverAddress)
                    put("server_port", profile.serverPort)
                    put("password", profile.password)
                }
                ProtocolType.SHADOWSOCKS -> {
                    put("type", "shadowsocks")
                    put("server", profile.serverAddress)
                    put("server_port", profile.serverPort)
                    put("method", profile.cipherMethod)
                    put("password", profile.password)
                }
                ProtocolType.HYSTERIA2 -> {
                    put("type", "hysteria2")
                    put("server", profile.serverAddress)
                    put("server_port", profile.serverPort)
                    put("password", profile.password)
                }
                ProtocolType.TUIC -> {
                    put("type", "tuic")
                    put("server", profile.serverAddress)
                    put("server_port", profile.serverPort)
                    put("uuid", profile.uuid)
                    put("password", profile.password)
                    put("congestion_control", profile.congestionControl)
                }
                ProtocolType.WIREGUARD -> {
                    put("type", "wireguard")
                    put("server", profile.serverAddress)
                    put("server_port", profile.serverPort)
                    put("private_key", profile.privateKey)
                    put("peer_public_key", profile.peerPublicKey)
                    put("local_address", JSONArray().put(profile.localAddress))
                    put("mtu", profile.mtu)
                }
                else -> {
                    put("type", "direct")
                }
            }

            val cleanProfileFp = sanitizeFingerprint(profile.fingerprint)
            val cleanSettingsFp = sanitizeFingerprint(settings.utlsFingerprint)
            val effectiveFingerprint = when {
                cleanProfileFp.isNotEmpty() -> cleanProfileFp
                cleanSettingsFp.isNotEmpty() -> cleanSettingsFp
                profile.security == SecurityType.REALITY -> "chrome"
                else -> ""
            }

            if (profile.security == SecurityType.TLS || profile.security == SecurityType.REALITY) {
                val tlsObj = JSONObject().apply {
                    put("enabled", true)
                    val sniTarget = profile.sni.ifBlank { profile.host }.ifBlank { profile.serverAddress }
                    if (sniTarget.isNotEmpty()) put("server_name", sniTarget)
                    if (profile.allowInsecure) put("insecure", true)
                    if (profile.alpn.isNotEmpty()) put("alpn", JSONArray(profile.alpn))
                    if (profile.security == SecurityType.REALITY) {
                        put("reality", JSONObject().apply {
                            put("enabled", true)
                            put("public_key", profile.publicKey)
                            put("short_id", profile.shortId)
                        })
                    }
                    if (effectiveFingerprint.isNotEmpty()) {
                        put("utls", JSONObject().apply {
                            put("enabled", true)
                            put("fingerprint", effectiveFingerprint)
                        })
                    }
                }
                put("tls", tlsObj)
            }

            if (profile.transport == TransportType.WS) {
                put("transport", JSONObject().apply {
                    put("type", "ws")
                    if (profile.path.isNotEmpty()) put("path", profile.path)
                    if (profile.host.isNotEmpty()) {
                        put("headers", JSONObject().apply {
                            put("Host", profile.host)
                        })
                    }
                })
            } else if (profile.transport == TransportType.GRPC) {
                put("transport", JSONObject().apply {
                    put("type", "grpc")
                    if (profile.serviceName.isNotEmpty()) put("service_name", profile.serviceName)
                })
            }
        }
    }
}
