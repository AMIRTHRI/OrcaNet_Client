package com.example.data.parser

import android.util.Base64
import com.example.model.Profile
import com.example.model.ProtocolType
import com.example.model.SecurityType
import com.example.model.TransportType
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID

object ShareLinkParser {

    private val INVISIBLE_CHAR_REGEX = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060\\uFEFF]")
    private val TLS_CDN_PORTS = setOf(443, 2053, 2083, 2087, 2096, 8443)

    private fun sanitizeRawInput(input: String): String {
        return input.replace(INVISIBLE_CHAR_REGEX, "").trim()
    }

    /**
     * Parses raw input text which may contain:
     * - A single share link
     * - Multiple share links (one per line)
     * - A base64-encoded subscription blob
     * - Mixed base64 or URL-encoded lines
     * - Raw Xray JSON configuration (`{"outbounds":[...]}` or single outbound JSON)
     */
    fun parseSubscription(rawInput: String): List<Profile> = parse(rawInput)

    fun parse(rawInput: String): List<Profile> {
        val trimmed = sanitizeRawInput(rawInput)
        if (trimmed.isEmpty()) return emptyList()

        // 0. Try raw Xray JSON configuration
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            val jsonProfiles = parseXrayJsonConfig(trimmed)
            if (jsonProfiles.isNotEmpty()) return jsonProfiles
        }

        // 1. Try decoding as base64 subscription payload
        val decodedLines = tryDecodeBase64Subscription(trimmed)
        val candidateLines = decodedLines ?: trimmed.lines()

        val results = mutableListOf<Profile>()
        for (line in candidateLines) {
            val link = line.trim()
            if (link.isEmpty() || link.startsWith("#") || link.startsWith("//") || link.startsWith(";")) continue

            val profile = parseSingleLink(link)
            if (profile != null) {
                results.add(profile)
            } else {
                // If the single line itself is base64 encoded without scheme
                val subDecoded = decodeBase64Safe(link)
                if (subDecoded != null) {
                    val trimmedSubDecoded = subDecoded.trim()
                    if (trimmedSubDecoded.startsWith("{") || trimmedSubDecoded.startsWith("[")) {
                        results.addAll(parseXrayJsonConfig(trimmedSubDecoded))
                    } else if (trimmedSubDecoded.contains("://")) {
                        for (subLine in trimmedSubDecoded.lines()) {
                            val trimmedSub = subLine.trim()
                            if (trimmedSub.isNotEmpty() && !trimmedSub.startsWith("#")) {
                                parseSingleLink(trimmedSub)?.let { results.add(it) }
                            }
                        }
                    }
                }
            }
        }
        return results
    }

    fun parseXrayJsonConfig(rawJson: String): List<Profile> {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return emptyList()
        return try {
            val outboundsArray: JSONArray = when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                else -> {
                    val root = JSONObject(trimmed)
                    when {
                        root.has("outbounds") -> root.getJSONArray("outbounds")
                        root.has("protocol") -> JSONArray().put(root)
                        else -> JSONArray()
                    }
                }
            }
            val parsed = mutableListOf<Profile>()
            for (i in 0 until outboundsArray.length()) {
                val obj = outboundsArray.optJSONObject(i) ?: continue
                parseXrayOutboundJson(obj)?.let { parsed.add(it) }
            }
            parsed
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseXrayOutboundJson(outbound: JSONObject): Profile? {
        val protoStr = outbound.optString("protocol", "").lowercase().trim()
        if (protoStr.isEmpty() || protoStr == "freedom" || protoStr == "blackhole" || protoStr == "dns") {
            return null
        }

        val tagName = outbound.optString("tag", "").trim()
        val settings = outbound.optJSONObject("settings") ?: JSONObject()
        val stream = outbound.optJSONObject("streamSettings") ?: JSONObject()

        val networkStr = stream.optString("network", "tcp").lowercase().trim()
        val transport = when (networkStr) {
            "ws" -> TransportType.WS
            "grpc" -> TransportType.GRPC
            "httpupgrade" -> TransportType.HTTP_UPGRADE
            "splithttp", "xhttp" -> TransportType.SPLIT_HTTP
            "h2", "http" -> TransportType.HTTP2
            "kcp", "mkcp" -> TransportType.MKCP
            "quic" -> TransportType.QUIC
            else -> TransportType.TCP
        }

        val securityStr = stream.optString("security", "none").lowercase().trim()
        val security = when (securityStr) {
            "reality" -> SecurityType.REALITY
            "tls" -> SecurityType.TLS
            "xtls" -> SecurityType.XTLS
            else -> SecurityType.NONE
        }

        val tlsObj = stream.optJSONObject("tlsSettings")
        val realityObj = stream.optJSONObject("realitySettings")
        val secSettings = realityObj ?: tlsObj

        val sni = secSettings?.optString("serverName", "").orEmpty().trim()
            .ifBlank { realityObj?.optJSONArray("serverNames")?.optString(0, "").orEmpty().trim() }
        val rawFp = secSettings?.optString("fingerprint", "").orEmpty().trim()
        val fingerprint = if (rawFp.equals("none", ignoreCase = true)) "" else rawFp
        val allowInsecure = secSettings?.optBoolean("allowInsecure", false) ?: false
        val alpnList = mutableListOf<String>().apply {
            val arr = tlsObj?.optJSONArray("alpn")
            if (arr != null) {
                for (idx in 0 until arr.length()) {
                    val item = arr.optString(idx, "").trim()
                    if (item.isNotEmpty()) add(item)
                }
            }
        }
        val publicKey = (realityObj?.optString("publicKey", "").orEmpty().trim())
            .ifBlank { realityObj?.optJSONObject("settings")?.optString("publicKey", "").orEmpty().trim() }
        val shortId = (realityObj?.optString("shortId", "").orEmpty().trim())
            .ifBlank { realityObj?.optJSONArray("shortIds")?.optString(0, "").orEmpty().trim() }
        val spiderX = (realityObj?.optString("spiderX", "").orEmpty().trim())
            .ifBlank { realityObj?.optJSONObject("settings")?.optString("spiderX", "").orEmpty().trim() }

        var path = ""
        var hostHeader = ""
        var serviceName = ""
        var kcpHeaderType = "none"
        var kcpSeed = ""

        when (transport) {
            TransportType.WS -> {
                val ws = stream.optJSONObject("wsSettings")
                path = ws?.optString("path", "").orEmpty()
                hostHeader = ws?.optString("host", "").orEmpty()
                    .ifBlank { ws?.optJSONObject("headers")?.optString("Host", "").orEmpty() }
            }
            TransportType.GRPC -> {
                val grpc = stream.optJSONObject("grpcSettings")
                serviceName = grpc?.optString("serviceName", "").orEmpty()
                    .ifBlank { grpc?.optString("path", "").orEmpty() }
                hostHeader = grpc?.optString("authority", "").orEmpty()
            }
            TransportType.HTTP_UPGRADE -> {
                val hu = stream.optJSONObject("httpupgradeSettings")
                path = hu?.optString("path", "").orEmpty()
                hostHeader = hu?.optString("host", "").orEmpty()
            }
            TransportType.SPLIT_HTTP, TransportType.HTTP2 -> {
                val sh = stream.optJSONObject("splithttpSettings")
                    ?: stream.optJSONObject("xhttpSettings")
                    ?: stream.optJSONObject("httpSettings")
                path = sh?.optString("path", "").orEmpty()
                val hostVal = sh?.optString("host", "").orEmpty()
                val hostArr = sh?.optJSONArray("host")?.optString(0, "").orEmpty()
                hostHeader = hostVal.ifBlank { hostArr }
            }
            TransportType.MKCP -> {
                val kcp = stream.optJSONObject("kcpSettings")
                kcpHeaderType = kcp?.optJSONObject("header")?.optString("type", "none").orEmpty().ifBlank { "none" }
                kcpSeed = kcp?.optString("seed", "").orEmpty()
            }
            else -> {}
        }

        return when (protoStr) {
            "vless", "vmess" -> {
                val vnext = settings.optJSONArray("vnext")?.optJSONObject(0) ?: return null
                val host = vnext.optString("address", "").trim()
                val port = vnext.optInt("port", 443)
                val user = vnext.optJSONArray("users")?.optJSONObject(0) ?: return null
                val uuid = user.optString("id", "").trim()
                if (host.isEmpty() || uuid.isEmpty()) return null
                val proto = if (protoStr == "vless") ProtocolType.VLESS else ProtocolType.VMESS
                val flow = if (proto == ProtocolType.VLESS) user.optString("flow", "").trim() else ""
                val cipher = if (proto == ProtocolType.VMESS) user.optString("security", "auto").ifBlank { "auto" } else "none"
                Profile(
                    id = UUID.randomUUID().toString(),
                    name = tagName.ifBlank { "${proto.name}-$host" },
                    serverAddress = host,
                    serverPort = port,
                    protocol = proto,
                    transport = transport,
                    security = security,
                    uuid = uuid,
                    cipherMethod = cipher,
                    sni = sni,
                    alpn = alpnList,
                    fingerprint = fingerprint,
                    allowInsecure = allowInsecure,
                    flow = flow,
                    publicKey = publicKey,
                    shortId = shortId,
                    spiderX = spiderX,
                    path = path,
                    host = hostHeader,
                    serviceName = serviceName,
                    kcpHeaderType = kcpHeaderType,
                    kcpSeed = kcpSeed,
                    rawShareLink = outbound.toString()
                )
            }
            "trojan" -> {
                val srv = settings.optJSONArray("servers")?.optJSONObject(0) ?: return null
                val host = srv.optString("address", "").trim()
                val port = srv.optInt("port", 443)
                val password = srv.optString("password", "")
                if (host.isEmpty() || password.isEmpty()) return null
                Profile(
                    id = UUID.randomUUID().toString(),
                    name = tagName.ifBlank { "Trojan-$host" },
                    serverAddress = host,
                    serverPort = port,
                    protocol = ProtocolType.TROJAN,
                    transport = transport,
                    security = if (security == SecurityType.NONE) SecurityType.TLS else security,
                    password = password,
                    sni = sni.ifBlank { host },
                    alpn = alpnList,
                    fingerprint = fingerprint,
                    allowInsecure = allowInsecure,
                    publicKey = publicKey,
                    shortId = shortId,
                    path = path,
                    host = hostHeader,
                    serviceName = serviceName,
                    rawShareLink = outbound.toString()
                )
            }
            "shadowsocks" -> {
                val srv = settings.optJSONArray("servers")?.optJSONObject(0) ?: return null
                val host = srv.optString("address", "").trim()
                val port = srv.optInt("port", 8388)
                val method = srv.optString("method", "chacha20-ietf-poly1305").trim()
                val password = srv.optString("password", "")
                if (host.isEmpty() || password.isEmpty()) return null
                Profile(
                    id = UUID.randomUUID().toString(),
                    name = tagName.ifBlank { "Shadowsocks-$host" },
                    serverAddress = host,
                    serverPort = port,
                    protocol = ProtocolType.SHADOWSOCKS,
                    transport = transport,
                    security = security,
                    cipherMethod = method,
                    password = password,
                    path = path,
                    host = hostHeader,
                    rawShareLink = outbound.toString()
                )
            }
            "hysteria", "hysteria2" -> {
                val host = settings.optString("address", "").trim()
                val port = settings.optInt("port", 443)
                val hy = stream.optJSONObject("hysteriaSettings")
                val auth = hy?.optString("auth", "").orEmpty().ifBlank { settings.optString("password", "") }
                if (host.isEmpty()) return null
                Profile(
                    id = UUID.randomUUID().toString(),
                    name = tagName.ifBlank { "Hysteria2-$host" },
                    serverAddress = host,
                    serverPort = port,
                    protocol = ProtocolType.HYSTERIA2,
                    security = SecurityType.TLS,
                    password = auth,
                    sni = sni.ifBlank { host },
                    alpn = alpnList.ifEmpty { listOf("h3") },
                    allowInsecure = allowInsecure,
                    rawShareLink = outbound.toString()
                )
            }
            "wireguard" -> {
                val peer = settings.optJSONArray("peers")?.optJSONObject(0) ?: return null
                val endpoint = peer.optString("endpoint", "").trim()
                val (host, port) = parseHostAndPort(endpoint, 51820)
                val privKey = settings.optString("secretKey", "").trim()
                val pubKey = peer.optString("publicKey", "").trim()
                if (host.isEmpty() || privKey.isEmpty() || pubKey.isEmpty()) return null
                val addrArr = settings.optJSONArray("address")
                val localAddrs = if (addrArr != null && addrArr.length() > 0) {
                    (0 until addrArr.length()).mapNotNull { addrArr.optString(it, "").takeIf { s -> s.isNotBlank() } }
                        .joinToString(",")
                } else {
                    "10.0.0.2/32"
                }
                val resArr = peer.optJSONArray("reserved")
                val reservedList = if (resArr != null) {
                    (0 until resArr.length()).map { resArr.optInt(it, 0) }
                } else {
                    emptyList()
                }
                Profile(
                    id = UUID.randomUUID().toString(),
                    name = tagName.ifBlank { "WireGuard-$host" },
                    serverAddress = host,
                    serverPort = port,
                    protocol = ProtocolType.WIREGUARD,
                    privateKey = privKey,
                    peerPublicKey = pubKey,
                    localAddress = localAddrs,
                    mtu = settings.optInt("mtu", 1420),
                    reserved = reservedList,
                    rawShareLink = outbound.toString()
                )
            }
            "socks" -> {
                val srv = settings.optJSONArray("servers")?.optJSONObject(0) ?: return null
                val host = srv.optString("address", "").trim()
                val port = srv.optInt("port", 1080)
                if (host.isEmpty()) return null
                val userObj = srv.optJSONArray("users")?.optJSONObject(0)
                Profile(
                    id = UUID.randomUUID().toString(),
                    name = tagName.ifBlank { "SOCKS-$host" },
                    serverAddress = host,
                    serverPort = port,
                    protocol = ProtocolType.SOCKS,
                    uuid = userObj?.optString("user", "").orEmpty(),
                    password = userObj?.optString("pass", "").orEmpty(),
                    rawShareLink = outbound.toString()
                )
            }
            else -> null
        }
    }

    private fun tryDecodeBase64Subscription(input: String): List<String>? {
        val trimmed = input.trim()
        // If it starts directly with a known URI scheme, it's already plain-text
        if (isKnownScheme(trimmed)) {
            return null
        }

        // Clean out whitespace and line breaks
        val clean = trimmed.replace("\r", "").replace("\n", "").replace(" ", "").trim()
        val decoded = decodeBase64Safe(clean) ?: return null
        return if (decoded.contains("://")) {
            decoded.lines()
        } else {
            null
        }
    }

    private fun isKnownScheme(text: String): Boolean {
        val lower = text.lowercase()
        return lower.startsWith("vless://") || lower.startsWith("vmess://") ||
                lower.startsWith("trojan://") || lower.startsWith("ss://") ||
                lower.startsWith("socks://") || lower.startsWith("socks5://") ||
                lower.startsWith("hysteria2://") || lower.startsWith("hy2://") ||
                lower.startsWith("tuic://") || lower.startsWith("wireguard://") ||
                lower.startsWith("http://") || lower.startsWith("https://")
    }

    fun parseSingleLink(link: String): Profile? {
        val trimmed = sanitizeRawInput(link)
        return try {
            val lower = trimmed.lowercase()
            when {
                lower.startsWith("vless://") -> parseVless(trimmed)
                lower.startsWith("vmess://") -> parseVmess(trimmed)
                lower.startsWith("trojan://") -> parseTrojan(trimmed)
                lower.startsWith("ss://") -> parseShadowsocks(trimmed)
                lower.startsWith("socks://") || lower.startsWith("socks5://") -> parseSocks(trimmed)
                lower.startsWith("hysteria2://") || lower.startsWith("hy2://") -> parseHysteria2(trimmed)
                lower.startsWith("tuic://") -> parseTuic(trimmed)
                lower.startsWith("wireguard://") -> parseWireguard(trimmed)
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    // --- VLESS Parser ---
    fun parseVless(link: String): Profile? {
        val cleanLink = sanitizeRawInput(link)
        val (mainPart, queryString, rawRemark) = splitUrlComponents(cleanLink, "vless://")
        val atIdx = mainPart.lastIndexOf('@')
        if (atIdx == -1) return null

        val uuid = decodePercentComponent(mainPart.substring(0, atIdx).trim())
        val hostPortPart = mainPart.substring(atIdx + 1).trim()
        val pathFromAuthority = if (hostPortPart.contains('/')) {
            "/" + hostPortPart.substringAfter('/').trim().trimStart('/')
        } else {
            ""
        }
        val (host, port) = parseHostAndPort(hostPortPart, 443)
        if (host.isEmpty() || uuid.isEmpty()) return null

        val queryParams = parseQueryParams(queryString)
        val remark = if (rawRemark.isNotBlank()) decodeRemark(rawRemark, "VLESS-$host") else "VLESS-$host"

        val typeParam = queryParams.getIgnoreCase("type", "net")
        val typeStr = typeParam?.lowercase()?.trim()?.ifBlank { null } ?: "tcp"
        val transport = when (typeStr) {
            "ws", "websocket" -> TransportType.WS
            "grpc", "gun" -> TransportType.GRPC
            "httpupgrade", "upgrade" -> TransportType.HTTP_UPGRADE
            "splithttp", "xhttp" -> TransportType.SPLIT_HTTP
            "h2", "http", "http2" -> TransportType.HTTP2
            "kcp", "mkcp" -> TransportType.MKCP
            "quic" -> TransportType.QUIC
            else -> TransportType.TCP
        }

        val rawSni = queryParams.getIgnoreCase("sni", "serverName", "peer")
        val rawHost = queryParams.getIgnoreCase("host")?.trim()
        val effectiveSni = (rawSni ?: "").trim()
        val explicitHost = (rawHost ?: "").trim()

        val rawSec = queryParams.getIgnoreCase("security")?.lowercase()?.trim()?.ifBlank { null }
        val tlsFlag = queryParams.getIgnoreCase("tls")?.lowercase() in listOf("1", "true", "tls")
        val isAllowInsecure = queryParams.getIgnoreCase("allowInsecure", "insecure")?.lowercase() in listOf("1", "true")
        val pbkVal = queryParams.getIgnoreCase("pbk").orEmpty()
        val sidVal = queryParams.getIgnoreCase("sid").orEmpty()
        val spxVal = queryParams.getIgnoreCase("spx").orEmpty()
        val alpnRaw = queryParams.getIgnoreCase("alpn")
        val hasRealityHint = pbkVal.isNotBlank()
        val hasExplicitTls = rawSec == "tls" || rawSec == "ssl" || tlsFlag || hasRealityHint || !alpnRaw.isNullOrBlank() || isAllowInsecure
        val hasTlsHint = hasExplicitTls || (effectiveSni.isNotEmpty() && port in TLS_CDN_PORTS) || (typeStr in listOf("ws", "websocket", "grpc", "gun", "httpupgrade", "upgrade", "splithttp", "xhttp", "h2", "http", "http2") && port in TLS_CDN_PORTS)

        val security = when {
            rawSec == "reality" || (rawSec == null && hasRealityHint) -> SecurityType.REALITY
            rawSec == "tls" || rawSec == "ssl" || (rawSec == null && hasTlsHint) -> SecurityType.TLS
            rawSec == "xtls" -> SecurityType.XTLS
            else -> SecurityType.NONE
        }

        val alpnList = alpnRaw?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() && it.lowercase() != "none" && it.lowercase() != "null" } ?: emptyList()

        val rawFp = queryParams.getIgnoreCase("fp")?.trim()
        // Leave empty when fp= is omitted so global Anti-DPI uTLS setting applies dynamically (REALITY still falls back in ConfigBuilder)
        val parsedFp = when {
            rawFp.isNullOrBlank() || rawFp.equals("none", ignoreCase = true) -> ""
            else -> rawFp
        }

        val rawPath = queryParams.getIgnoreCase("path")?.ifBlank { null } ?: pathFromAuthority
        val resolvedServiceName = (queryParams.getIgnoreCase("serviceName", "service_name")?.ifBlank { null }
            ?: if (transport == TransportType.GRPC) rawPath else "")
            .trim()
            .let { if (transport == TransportType.GRPC) it.trimStart('/') else it }

        val rawFlow = queryParams.getIgnoreCase("flow")?.trim().orEmpty()
        val flow = when (rawFlow.lowercase()) {
            "xtls-rprx-vision", "vision" -> "xtls-rprx-vision"
            "xtls-rprx-vision-udp443" -> "xtls-rprx-vision-udp443"
            else -> ""
        }

        return Profile(
            id = UUID.randomUUID().toString(),
            name = remark,
            serverAddress = host,
            serverPort = port,
            protocol = ProtocolType.VLESS,
            transport = transport,
            security = security,
            uuid = uuid,
            sni = effectiveSni,
            alpn = alpnList,
            fingerprint = parsedFp,
            allowInsecure = isAllowInsecure,
            flow = flow,
            publicKey = pbkVal,
            shortId = sidVal,
            spiderX = spxVal,
            path = rawPath,
            host = explicitHost,
            serviceName = resolvedServiceName,
            kcpHeaderType = queryParams.getIgnoreCase("headerType")?.ifBlank { null } ?: "none",
            kcpSeed = queryParams.getIgnoreCase("seed").orEmpty(),
            rawShareLink = cleanLink
        )
    }

    private fun formatBracketedHost(address: String): String {
        val clean = address.trim()
        return if (clean.contains(':') && !clean.startsWith("[")) "[$clean]" else clean
    }

    fun generateVless(profile: Profile): String {
        val builder = StringBuilder("vless://")
        builder.append(profile.uuid).append("@").append(formatBracketedHost(profile.serverAddress)).append(":").append(profile.serverPort)
        val params = mutableListOf<String>()

        params.add("type=" + profile.transport.name.lowercase().replace("_", ""))
        val sec = when (profile.security) {
            SecurityType.REALITY -> "reality"
            SecurityType.TLS -> "tls"
            SecurityType.XTLS -> "xtls"
            SecurityType.NONE -> "none"
        }
        params.add("security=$sec")

        if (profile.sni.isNotEmpty()) params.add("sni=" + urlEncode(profile.sni))
        if (profile.flow.isNotEmpty()) params.add("flow=" + urlEncode(profile.flow))
        if (profile.fingerprint.isNotEmpty()) params.add("fp=" + profile.fingerprint)
        if (profile.alpn.isNotEmpty()) params.add("alpn=" + profile.alpn.joinToString(","))
        if (profile.publicKey.isNotEmpty()) params.add("pbk=" + urlEncode(profile.publicKey))
        if (profile.shortId.isNotEmpty()) params.add("sid=" + urlEncode(profile.shortId))
        if (profile.spiderX.isNotEmpty()) params.add("spx=" + urlEncode(profile.spiderX))
        if (profile.path.isNotEmpty()) params.add("path=" + urlEncode(profile.path))
        if (profile.host.isNotEmpty()) params.add("host=" + urlEncode(profile.host))
        if (profile.serviceName.isNotEmpty()) params.add("serviceName=" + urlEncode(profile.serviceName))
        if (profile.allowInsecure) params.add("allowInsecure=1")

        if (params.isNotEmpty()) {
            builder.append("?").append(params.joinToString("&"))
        }
        builder.append("#").append(urlEncode(profile.name))
        return builder.toString()
    }

    // --- VMess Parser ---
    fun parseVmess(link: String): Profile? {
        val rawAfterScheme = link.substringAfter("://").trim()
        val hashIdx = rawAfterScheme.indexOf('#')
        val base64Content = (if (hashIdx != -1) rawAfterScheme.substring(0, hashIdx) else rawAfterScheme)
            .substringBefore('?')
            .trim()
        val fragmentRemark = if (hashIdx != -1) {
            decodeRemark(rawAfterScheme.substring(hashIdx + 1), "")
        } else {
            ""
        }
        val jsonStr = decodeBase64Safe(base64Content) ?: return null
        val json = JSONObject(jsonStr)

        val host = json.optString("add").trim()
        if (host.isEmpty()) return null

        val port = when (val p = json.opt("port")) {
            is Number -> p.toInt()
            is String -> p.trim().toIntOrNull() ?: 443
            else -> 443
        }
        val uuid = json.optString("id").trim()
        if (uuid.isEmpty()) return null
        val aid = when (val a = json.opt("aid")) {
            is Number -> a.toInt()
            is String -> a.trim().toIntOrNull() ?: 0
            else -> 0
        }
        val remark = json.optString("ps", "").trim()
            .ifBlank { fragmentRemark }
            .ifBlank { "VMess-$host" }
        val net = json.optString("net", "tcp").lowercase().trim()
        val tls = json.optString("tls", "").lowercase().trim()
        val path = json.optString("path", "").trim()
        val hostHeader = json.optString("host", "").trim()
        val rawSni = json.optString("sni", "").trim()
        val sni = rawSni.ifBlank { if (tls == "tls") hostHeader else "" }
        val cipher = json.optString("scy", "auto").trim().ifBlank { "auto" }
        val rawFp = json.optString("fp", "").trim()
        val fingerprint = when {
            rawFp.isEmpty() || rawFp.equals("none", ignoreCase = true) -> ""
            else -> rawFp
        }
        val alpnList = json.optString("alpn", "")
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val allowInsecure = when (val ins = json.opt("allowInsecure")) {
            is Boolean -> ins
            is Number -> ins.toInt() == 1
            is String -> ins == "1" || ins.equals("true", ignoreCase = true)
            else -> json.optBoolean("skip-cert-verify", false)
        }

        val transport = when (net) {
            "ws" -> TransportType.WS
            "grpc" -> TransportType.GRPC
            "h2", "http" -> TransportType.HTTP2
            "kcp", "mkcp" -> TransportType.MKCP
            "quic" -> TransportType.QUIC
            "httpupgrade" -> TransportType.HTTP_UPGRADE
            "splithttp", "xhttp" -> TransportType.SPLIT_HTTP
            else -> TransportType.TCP
        }

        val security = if (tls == "tls") SecurityType.TLS else SecurityType.NONE
        val normalizedServiceName = if (transport == TransportType.GRPC) path.trim().trimStart('/') else ""

        return Profile(
            id = UUID.randomUUID().toString(),
            name = remark,
            serverAddress = host,
            serverPort = port,
            protocol = ProtocolType.VMESS,
            transport = transport,
            security = security,
            uuid = uuid,
            alterId = aid,
            cipherMethod = cipher,
            sni = sni,
            alpn = alpnList,
            fingerprint = fingerprint,
            allowInsecure = allowInsecure,
            path = path,
            host = hostHeader,
            serviceName = normalizedServiceName,
            kcpHeaderType = json.optString("type", "none").trim().ifBlank { "none" },
            rawShareLink = link
        )
    }

    fun generateVmess(profile: Profile): String {
        val json = JSONObject().apply {
            put("v", "2")
            put("ps", profile.name)
            put("add", profile.serverAddress)
            put("port", profile.serverPort)
            put("id", profile.uuid)
            put("aid", profile.alterId)
            put("scy", if (profile.cipherMethod.isNotEmpty()) profile.cipherMethod else "auto")
            put("net", when (profile.transport) {
                TransportType.WS -> "ws"
                TransportType.GRPC -> "grpc"
                TransportType.HTTP_UPGRADE -> "httpupgrade"
                TransportType.SPLIT_HTTP -> "xhttp"
                TransportType.HTTP2 -> "h2"
                TransportType.MKCP -> "kcp"
                TransportType.QUIC -> "quic"
                else -> "tcp"
            })
            put("type", "none")
            put("host", profile.host)
            put("path", profile.path)
            put("tls", if (profile.security == SecurityType.TLS) "tls" else "")
            put("sni", profile.sni)
            if (profile.fingerprint.isNotEmpty()) put("fp", profile.fingerprint)
            if (profile.alpn.isNotEmpty()) put("alpn", profile.alpn.joinToString(","))
            if (profile.allowInsecure) put("allowInsecure", true)
        }
        val encoded = Base64.encodeToString(json.toString().toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
        return "vmess://$encoded"
    }

    // --- Trojan Parser ---
    fun parseTrojan(link: String): Profile? {
        val (mainPart, queryString, rawRemark) = splitUrlComponents(link, "trojan://")
        val atIdx = mainPart.lastIndexOf('@')
        if (atIdx == -1) return null

        val password = decodePercentComponent(mainPart.substring(0, atIdx).trim())
        val hostPortPart = mainPart.substring(atIdx + 1).trim()
        val pathFromAuthority = if (hostPortPart.contains('/')) {
            "/" + hostPortPart.substringAfter('/').trim().trimStart('/')
        } else {
            ""
        }
        val (host, port) = parseHostAndPort(hostPortPart, 443)
        if (host.isEmpty() || password.isEmpty()) return null

        val queryParams = parseQueryParams(queryString)
        val remark = if (rawRemark.isNotBlank()) decodeRemark(rawRemark, "Trojan-$host") else "Trojan-$host"

        val rawSni = queryParams.getIgnoreCase("sni", "serverName", "peer")
        val rawHost = queryParams.getIgnoreCase("host")?.trim()
        val effectiveSni = (rawSni ?: rawHost ?: host).trim()
        val explicitHost = (rawHost ?: "").trim()

        val securityStr = queryParams.getIgnoreCase("security")?.lowercase()?.trim() ?: "tls"
        val security = when (securityStr) {
            "none" -> SecurityType.NONE
            "reality" -> SecurityType.REALITY
            else -> SecurityType.TLS
        }

        val typeParam = queryParams.getIgnoreCase("type", "net")
        val typeStr = typeParam?.lowercase()?.trim()?.ifBlank { null } ?: "tcp"
        val transport = when (typeStr) {
            "ws", "websocket" -> TransportType.WS
            "grpc", "gun" -> TransportType.GRPC
            "httpupgrade", "upgrade" -> TransportType.HTTP_UPGRADE
            "splithttp", "xhttp" -> TransportType.SPLIT_HTTP
            "h2", "http", "http2" -> TransportType.HTTP2
            "kcp", "mkcp" -> TransportType.MKCP
            "quic" -> TransportType.QUIC
            else -> TransportType.TCP
        }
        val alpnList = queryParams.getIgnoreCase("alpn")?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

        val rawFp = queryParams.getIgnoreCase("fp")?.trim()
        val parsedFp = when {
            rawFp.isNullOrBlank() || rawFp.equals("none", ignoreCase = true) -> ""
            else -> rawFp
        }

        val isAllowInsecure = queryParams.getIgnoreCase("allowInsecure", "insecure")?.lowercase() in listOf("1", "true")

        val rawPath = queryParams.getIgnoreCase("path")?.ifBlank { null } ?: pathFromAuthority
        val trojanServiceName = (queryParams.getIgnoreCase("serviceName", "service_name")?.ifBlank { null }
            ?: if (transport == TransportType.GRPC) rawPath else "")
            .trim()
            .let { if (transport == TransportType.GRPC) it.trimStart('/') else it }

        return Profile(
            id = UUID.randomUUID().toString(),
            name = remark,
            serverAddress = host,
            serverPort = port,
            protocol = ProtocolType.TROJAN,
            transport = transport,
            security = security,
            password = password,
            sni = effectiveSni,
            alpn = alpnList,
            fingerprint = parsedFp,
            publicKey = queryParams.getIgnoreCase("pbk").orEmpty(),
            shortId = queryParams.getIgnoreCase("sid").orEmpty(),
            spiderX = queryParams.getIgnoreCase("spx").orEmpty(),
            path = rawPath,
            host = explicitHost,
            serviceName = trojanServiceName,
            allowInsecure = isAllowInsecure,
            rawShareLink = link
        )
    }

    fun generateTrojan(profile: Profile): String {
        val builder = StringBuilder("trojan://")
        builder.append(profile.password).append("@").append(formatBracketedHost(profile.serverAddress)).append(":").append(profile.serverPort)
        val params = mutableListOf<String>()
        params.add("type=" + profile.transport.name.lowercase().replace("_", ""))
        val sec = when (profile.security) {
            SecurityType.REALITY -> "reality"
            SecurityType.TLS, SecurityType.XTLS -> "tls"
            SecurityType.NONE -> "none"
        }
        params.add("security=$sec")
        if (profile.sni.isNotEmpty()) params.add("sni=" + urlEncode(profile.sni))
        if (profile.fingerprint.isNotEmpty()) params.add("fp=" + profile.fingerprint)
        if (profile.alpn.isNotEmpty()) params.add("alpn=" + profile.alpn.joinToString(","))
        if (profile.publicKey.isNotEmpty()) params.add("pbk=" + urlEncode(profile.publicKey))
        if (profile.shortId.isNotEmpty()) params.add("sid=" + urlEncode(profile.shortId))
        if (profile.spiderX.isNotEmpty()) params.add("spx=" + urlEncode(profile.spiderX))
        if (profile.path.isNotEmpty()) params.add("path=" + urlEncode(profile.path))
        if (profile.host.isNotEmpty()) params.add("host=" + urlEncode(profile.host))
        if (profile.serviceName.isNotEmpty()) params.add("serviceName=" + urlEncode(profile.serviceName))
        if (profile.allowInsecure) params.add("allowInsecure=1")
        if (params.isNotEmpty()) builder.append("?").append(params.joinToString("&"))
        builder.append("#").append(urlEncode(profile.name))
        return builder.toString()
    }

    // --- Shadowsocks Parser ---
    fun parseShadowsocks(link: String): Profile? {
        val (mainPart, queryString, rawRemark) = splitUrlComponents(link, "ss://")
        val remark = if (rawRemark.isNotBlank()) decodeRemark(rawRemark, "Shadowsocks") else "Shadowsocks"

        var method = "chacha20-ietf-poly1305"
        var password = ""
        var host = ""
        var port = 8388

        if (mainPart.contains("@")) {
            // SIP002 format: ss://base64(method:password)@host:port or ss://method:password@host:port
            val userPart = decodePercentComponent(mainPart.substringBefore("@").trim())
            val hostPortPart = mainPart.substringAfter("@").trim()

            val decodedUser = decodeBase64Safe(userPart)
            if (decodedUser != null && decodedUser.contains(":")) {
                method = decodedUser.substringBefore(":").trim()
                password = decodedUser.substringAfter(":")
            } else if (userPart.contains(":")) {
                method = userPart.substringBefore(":").trim()
                password = userPart.substringAfter(":")
            }

            val hp = parseHostAndPort(hostPortPart, 8388)
            host = hp.first
            port = hp.second
        } else {
            // Legacy format: ss://base64(method:password@host:port)
            val decoded = decodeBase64Safe(mainPart.substringBefore("/")) ?: return null
            val atIdx = decoded.lastIndexOf("@")
            if (atIdx != -1) {
                val user = decoded.substring(0, atIdx)
                val hostPort = decoded.substring(atIdx + 1)
                method = user.substringBefore(":").trim()
                password = user.substringAfter(":")
                val hp = parseHostAndPort(hostPort, 8388)
                host = hp.first
                port = hp.second
            }
        }

        if (host.isEmpty() || password.isEmpty()) return null

        val queryParams = parseQueryParams(queryString)
        val pluginSpec = queryParams.getIgnoreCase("plugin").orEmpty()
        var ssTransport = TransportType.TCP
        var ssSecurity = SecurityType.NONE
        var ssHost = ""
        var ssPath = ""
        var ssSni = ""
        var ssFingerprint = ""

        if (pluginSpec.isNotBlank()) {
            val tokens = pluginSpec.split(";").map { it.trim() }.filter { it.isNotEmpty() }
            val pluginName = tokens.firstOrNull()?.lowercase().orEmpty()
            val opts = mutableMapOf<String, String>()
            val flags = mutableSetOf<String>()
            for (tok in tokens.drop(1)) {
                val eq = tok.indexOf('=')
                if (eq > 0) {
                    opts[tok.substring(0, eq).trim().lowercase()] = tok.substring(eq + 1).trim()
                } else {
                    flags.add(tok.lowercase())
                }
            }
            if (pluginName.contains("v2ray-plugin") && opts["mode"].equals("websocket", ignoreCase = true)) {
                ssTransport = TransportType.WS
                ssHost = opts["host"].orEmpty()
                ssPath = opts["path"]?.ifBlank { "/" } ?: "/"
                if (flags.contains("tls") || opts["tls"] == "1" || opts["tls"].equals("true", true)) {
                    ssSecurity = SecurityType.TLS
                    ssSni = ssHost.ifBlank { host }
                    ssFingerprint = ""
                }
            } else if ((pluginName.contains("obfs-local") || pluginName.contains("simple-obfs")) &&
                opts["obfs"].equals("http", ignoreCase = true)
            ) {
                ssTransport = TransportType.TCP
                ssHost = opts["obfs-host"].orEmpty()
                ssPath = opts["obfs-uri"]?.ifBlank { "/" } ?: "/"
            }
        }

        return Profile(
            id = UUID.randomUUID().toString(),
            name = remark,
            serverAddress = host,
            serverPort = port,
            protocol = ProtocolType.SHADOWSOCKS,
            transport = ssTransport,
            security = ssSecurity,
            cipherMethod = method,
            password = password,
            sni = ssSni,
            fingerprint = ssFingerprint,
            path = ssPath,
            host = ssHost,
            rawShareLink = link
        )
    }

    fun generateShadowsocks(profile: Profile): String {
        val userAuth = "${profile.cipherMethod}:${profile.password}"
        val encodedUser = Base64.encodeToString(userAuth.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
        return "ss://$encodedUser@${formatBracketedHost(profile.serverAddress)}:${profile.serverPort}#${urlEncode(profile.name)}"
    }

    // --- SOCKS Parser ---
    fun parseSocks(link: String): Profile? {
        val prefix = if (link.lowercase().startsWith("socks5://")) "socks5://" else "socks://"
        val (mainPart, _, rawRemark) = splitUrlComponents(link, prefix)
        val atIdx = mainPart.lastIndexOf('@')
        val (userPass, hostPortPart) = if (atIdx != -1) {
            mainPart.substring(0, atIdx) to mainPart.substring(atIdx + 1)
        } else {
            "" to mainPart
        }

        val (host, port) = parseHostAndPort(hostPortPart, 1080)
        if (host.isEmpty()) return null

        val user = userPass.substringBefore(":")
        val pass = if (userPass.contains(":")) userPass.substringAfter(":") else ""
        val remark = if (rawRemark.isNotBlank()) decodeRemark(rawRemark, "SOCKS-$host") else "SOCKS-$host"

        return Profile(
            id = UUID.randomUUID().toString(),
            name = remark,
            serverAddress = host,
            serverPort = port,
            protocol = ProtocolType.SOCKS,
            uuid = user,
            password = pass,
            rawShareLink = link
        )
    }

    // --- Hysteria2 Parser ---
    fun parseHysteria2(link: String): Profile? {
        val prefix = if (link.lowercase().startsWith("hysteria2://")) "hysteria2://" else "hy2://"
        val (mainPart, queryString, rawRemark) = splitUrlComponents(link, prefix)
        val atIdx = mainPart.lastIndexOf('@')
        val auth = if (atIdx != -1) decodePercentComponent(mainPart.substring(0, atIdx).trim()) else ""
        val hostPortPart = if (atIdx != -1) mainPart.substring(atIdx + 1) else mainPart

        val (host, port) = parseHostAndPort(hostPortPart, 443)
        if (host.isEmpty()) return null

        val queryParams = parseQueryParams(queryString)
        val remark = if (rawRemark.isNotBlank()) decodeRemark(rawRemark, "Hysteria2-$host") else "Hysteria2-$host"
        val alpnList = queryParams.getIgnoreCase("alpn")
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.ifEmpty { listOf("h3") }
            ?: listOf("h3")

        return Profile(
            id = UUID.randomUUID().toString(),
            name = remark,
            serverAddress = host,
            serverPort = port,
            protocol = ProtocolType.HYSTERIA2,
            security = SecurityType.TLS,
            password = auth,
            sni = queryParams.getIgnoreCase("sni")?.ifBlank { null } ?: host,
            alpn = alpnList,
            allowInsecure = queryParams.getIgnoreCase("insecure", "allowInsecure")?.lowercase() in listOf("1", "true"),
            rawShareLink = link
        )
    }

    // --- TUIC Parser ---
    fun parseTuic(link: String): Profile? {
        val (mainPart, queryString, rawRemark) = splitUrlComponents(link, "tuic://")
        val atIdx = mainPart.lastIndexOf('@')
        val auth = if (atIdx != -1) decodePercentComponent(mainPart.substring(0, atIdx)) else ""
        val hostPortPart = if (atIdx != -1) mainPart.substring(atIdx + 1) else mainPart

        val (host, port) = parseHostAndPort(hostPortPart, 8443)
        if (host.isEmpty()) return null

        val uuid = auth.substringBefore(":")
        val pass = if (auth.contains(":")) auth.substringAfter(":") else ""
        val queryParams = parseQueryParams(queryString)
        val remark = if (rawRemark.isNotBlank()) decodeRemark(rawRemark, "TUIC-$host") else "TUIC-$host"

        return Profile(
            id = UUID.randomUUID().toString(),
            name = remark,
            serverAddress = host,
            serverPort = port,
            protocol = ProtocolType.TUIC,
            security = SecurityType.TLS,
            uuid = uuid,
            password = pass,
            sni = queryParams.getIgnoreCase("sni")?.ifBlank { null } ?: host,
            congestionControl = queryParams.getIgnoreCase("congestion_control", "congestionControl") ?: "bbr",
            rawShareLink = link
        )
    }

    // --- WireGuard Parser ---
    fun parseWireguard(link: String): Profile? {
        val (mainPart, queryString, rawRemark) = splitUrlComponents(link, "wireguard://")
        val atIdx = mainPart.lastIndexOf('@')
        val privateKey = if (atIdx != -1) decodePercentComponent(mainPart.substring(0, atIdx).trim()) else ""
        val hostPortPart = if (atIdx != -1) mainPart.substring(atIdx + 1) else mainPart

        val (host, port) = parseHostAndPort(hostPortPart, 51820)
        if (host.isEmpty()) return null

        val queryParams = parseQueryParams(queryString)
        val remark = if (rawRemark.isNotBlank()) decodeRemark(rawRemark, "WireGuard-$host") else "WireGuard-$host"

        val reservedList = queryParams.getIgnoreCase("reserved")
            ?.split(",")
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?: emptyList()

        return Profile(
            id = UUID.randomUUID().toString(),
            name = remark,
            serverAddress = host,
            serverPort = port,
            protocol = ProtocolType.WIREGUARD,
            privateKey = privateKey,
            peerPublicKey = queryParams.getIgnoreCase("public_key", "publickey", "pubKey") ?: "",
            localAddress = queryParams.getIgnoreCase("address") ?: "10.0.0.2/32",
            mtu = queryParams.getIgnoreCase("mtu")?.toIntOrNull() ?: 1420,
            reserved = reservedList,
            rawShareLink = link
        )
    }

    // --- URL Decomposition Helpers ---
    data class UrlComponents(
        val authorityPart: String,
        val queryString: String,
        val fragment: String
    )

    private fun splitUrlComponents(link: String, schemePrefix: String): UrlComponents {
        // Case-insensitive scheme stripping
        val withoutScheme = if (link.regionMatches(0, schemePrefix, 0, schemePrefix.length, ignoreCase = true)) {
            link.substring(schemePrefix.length).trim()
        } else {
            link.substringAfter("://").trim()
        }

        // Extract fragment (#remark)
        val hashIdx = withoutScheme.indexOf('#')
        val beforeHash = if (hashIdx != -1) withoutScheme.substring(0, hashIdx) else withoutScheme
        val fragment = if (hashIdx != -1) withoutScheme.substring(hashIdx + 1) else ""

        // Extract query parameters (?query)
        val qIdx = beforeHash.indexOf('?')
        val authority = if (qIdx != -1) beforeHash.substring(0, qIdx) else beforeHash
        val queryString = if (qIdx != -1) beforeHash.substring(qIdx + 1) else ""

        return UrlComponents(authority.trim(), queryString.trim(), fragment.trim())
    }

    private fun parseHostAndPort(hostPortStr: String, defaultPort: Int): Pair<String, Int> {
        // Strip any trailing path (e.g., "example.com:2083/" before "?type=ws")
        val clean = hostPortStr.trim().substringBefore('/').trim()
        if (clean.startsWith("[")) {
            // IPv6 address e.g. [2001:db8::1]:443
            val closeBracket = clean.indexOf(']')
            if (closeBracket != -1) {
                val host = clean.substring(1, closeBracket).trim()
                val remaining = clean.substring(closeBracket + 1).trim()
                val port = if (remaining.startsWith(":")) {
                    remaining.substring(1).trim().toIntOrNull() ?: defaultPort
                } else defaultPort
                return host to port
            }
        }

        val colonIdx = clean.lastIndexOf(':')
        return if (colonIdx != -1) {
            val host = clean.substring(0, colonIdx).trim()
            val port = clean.substring(colonIdx + 1).trim().toIntOrNull() ?: defaultPort
            host to port
        } else {
            clean to defaultPort
        }
    }

    private fun parseQueryParams(queryString: String): Map<String, String> {
        if (queryString.isEmpty()) return emptyMap()
        val result = mutableMapOf<String, String>()
        val pairs = queryString.split("&")
        for (pair in pairs) {
            val eqIdx = pair.indexOf('=')
            if (eqIdx != -1) {
                val key = pair.substring(0, eqIdx).trim()
                val rawVal = pair.substring(eqIdx + 1).trim()
                val value = decodePercentComponent(rawVal)
                result[key] = value
            } else if (pair.isNotEmpty()) {
                result[pair.trim()] = ""
            }
        }
        return result
    }

    private fun Map<String, String>.getIgnoreCase(vararg keys: String): String? {
        for (target in keys) {
            this[target]?.let { return it }
            entries.firstOrNull { it.key.equals(target, ignoreCase = true) }?.value?.let { return it }
        }
        return null
    }

    /**
     * Percent-decodes URI components (%XX) in UTF-8 without turning literal '+' into spaces
     * (preserving Base64/WireGuard keys, REALITY pbk, and passwords containing '+').
     */
    internal fun decodePercentComponent(raw: String): String {
        if (!raw.contains('%')) return raw
        return try {
            val out = java.io.ByteArrayOutputStream(raw.length)
            var i = 0
            while (i < raw.length) {
                val ch = raw[i]
                if (ch == '%' && i + 2 < raw.length) {
                    val hi = raw[i + 1].digitToIntOrNull(16)
                    val lo = raw[i + 2].digitToIntOrNull(16)
                    if (hi != null && lo != null) {
                        out.write((hi shl 4) or lo)
                        i += 3
                        continue
                    }
                }
                val bytes = ch.toString().toByteArray(StandardCharsets.UTF_8)
                out.write(bytes)
                i++
            }
            out.toString(StandardCharsets.UTF_8.name())
        } catch (_: Exception) {
            raw
        }
    }

    private fun decodeRemark(fragment: String?, defaultVal: String): String {
        if (fragment.isNullOrEmpty()) return defaultVal
        return try {
            URLDecoder.decode(fragment, StandardCharsets.UTF_8.name()).trim()
        } catch (_: Exception) {
            fragment.trim()
        }
    }

    private fun urlEncode(value: String): String {
        return try {
            URLEncoder.encode(value, StandardCharsets.UTF_8.name())
        } catch (_: Exception) {
            value
        }
    }

    fun decodeBase64Safe(input: String): String? {
        var clean = input.replace("\n", "").replace("\r", "").replace(" ", "").trim()
        if (clean.isEmpty()) return null

        // Fix padding if missing
        val remainder = clean.length % 4
        if (remainder == 2) clean += "=="
        else if (remainder == 3) clean += "="

        val decoders = listOf(
            { Base64.decode(clean, Base64.DEFAULT) },
            { Base64.decode(clean, Base64.URL_SAFE) },
            { Base64.decode(clean, Base64.NO_PADDING) },
            { java.util.Base64.getDecoder().decode(clean) },
            { java.util.Base64.getUrlDecoder().decode(clean) }
        )

        for (decodeFunc in decoders) {
            try {
                val bytes = decodeFunc()
                val str = String(bytes, StandardCharsets.UTF_8)
                if (str.isNotBlank()) return str
            } catch (_: Exception) { }
        }

        return null
    }
}
