package com.example

import com.example.core.config.ConfigBuilder
import com.example.data.preferences.OrcaAppSettings
import com.example.data.preferences.RoutingPreference
import com.example.model.Profile
import com.example.model.ProtocolType
import com.example.model.SecurityType
import com.example.model.TransportType
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ConfigBuilderTest {

    @Test
    fun testBuildXrayConfig_VlessReality() {
        val profile = Profile(
            id = UUID.randomUUID().toString(),
            name = "Frankfurt Reality",
            serverAddress = "198.51.100.1",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            transport = TransportType.GRPC,
            security = SecurityType.REALITY,
            uuid = "7f5241f3-3a6d-4952-ba64-586745103a89",
            flow = "xtls-rprx-vision",
            publicKey = "my_public_key_123",
            shortId = "abcd1234",
            sni = "gateway.icloud.com",
            serviceName = "orca-grpc"
        )

        val settings = OrcaAppSettings(
            routingPreference = RoutingPreference.BYPASS_IRAN
        )

        val jsonStr = ConfigBuilder.buildXrayConfig(profile, settings)
        assertNotNull(jsonStr)

        val root = JSONObject(jsonStr)
        assertTrue(root.has("inbounds"))
        assertTrue(root.has("outbounds"))
        assertTrue(root.has("routing"))

        // Check inbounds
        val inbounds = root.getJSONArray("inbounds")
        assertEquals(2, inbounds.length())
        assertEquals("socks", inbounds.getJSONObject(0).getString("protocol"))
        assertEquals(10808, inbounds.getJSONObject(0).getInt("port"))

        // Check outbounds
        val outbounds = root.getJSONArray("outbounds")
        val proxy = outbounds.getJSONObject(0)
        assertEquals("proxy", proxy.getString("tag"))
        assertEquals("vless", proxy.getString("protocol"))

        val stream = proxy.getJSONObject("streamSettings")
        assertEquals("grpc", stream.getString("network"))
        assertEquals("reality", stream.getString("security"))
        val reality = stream.getJSONObject("realitySettings")
        assertEquals("my_public_key_123", reality.getString("publicKey"))
        assertEquals("gateway.icloud.com", reality.getString("serverName"))

        // Check routing
        val routing = root.getJSONObject("routing")
        val rules = routing.getJSONArray("rules")
        assertTrue(rules.length() >= 2)
    }

    @Test
    fun testBuildSingBoxConfig_Hysteria2() {
        val profile = Profile(
            id = UUID.randomUUID().toString(),
            name = "Tokyo Hy2",
            serverAddress = "198.51.100.2",
            serverPort = 8443,
            protocol = ProtocolType.HYSTERIA2,
            password = "my-auth-token",
            sni = "fast.tokyo.jp"
        )

        val settings = OrcaAppSettings(
            routingPreference = RoutingPreference.GLOBAL
        )

        val jsonStr = ConfigBuilder.buildSingBoxConfig(profile, settings)
        assertNotNull(jsonStr)

        val root = JSONObject(jsonStr)
        assertTrue(root.has("outbounds"))
        val outbounds = root.getJSONArray("outbounds")
        val proxy = outbounds.getJSONObject(0)

        assertEquals("proxy", proxy.getString("tag"))
        assertEquals("hysteria2", proxy.getString("type"))
        assertEquals("198.51.100.2", proxy.getString("server"))
        assertEquals(8443, proxy.getInt("server_port"))
        assertEquals("my-auth-token", proxy.getString("password"))
    }

    @Test
    fun testBuildXrayConfig_AntiDpiFragmentAndUtls() {
        val profile = Profile(
            id = "exit_node",
            name = "Berlin TLS",
            serverAddress = "203.0.113.10",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            transport = TransportType.WS,
            security = SecurityType.TLS,
            uuid = "11111111-2222-3333-4444-555555555555",
            sni = "cdn.example.com",
            fingerprint = ""
        )

        val settings = OrcaAppSettings(
            isFragmentEnabled = true,
            fragmentPackets = "tlshello",
            fragmentLength = "100-200",
            fragmentInterval = "10-20",
            utlsFingerprint = "firefox"
        )

        val root = JSONObject(ConfigBuilder.buildXrayConfig(profile, settings))
        val outbounds = root.getJSONArray("outbounds")

        val proxy = outbounds.getJSONObject(0)
        assertEquals("proxy", proxy.getString("tag"))
        val stream = proxy.getJSONObject("streamSettings")
        assertEquals("firefox", stream.getJSONObject("tlsSettings").getString("fingerprint"))
        assertEquals("fragment", stream.getJSONObject("sockopt").getString("dialerProxy"))

        // Find fragment outbound
        var foundFragment = false
        for (i in 0 until outbounds.length()) {
            val out = outbounds.getJSONObject(i)
            if (out.getString("tag") == "fragment") {
                foundFragment = true
                assertEquals("freedom", out.getString("protocol"))
                val frag = out.getJSONObject("settings").getJSONObject("fragment")
                assertEquals("tlshello", frag.getString("packets"))
                assertEquals("100-200", frag.getString("length"))
                assertEquals("10-20", frag.getString("interval"))
            }
        }
        assertTrue(foundFragment)
    }

    @Test
    fun testBuildXrayAndSingBox_MultiHopWithFragment() {
        val relay = Profile(
            id = "relay_1",
            name = "Istanbul Relay",
            serverAddress = "198.51.100.5",
            serverPort = 443,
            protocol = ProtocolType.TROJAN,
            security = SecurityType.TLS,
            password = "relay-password",
            sni = "relay.example.com"
        )
        val exit = Profile(
            id = "exit_1",
            name = "Frankfurt Exit",
            serverAddress = "198.51.100.9",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            security = SecurityType.REALITY,
            uuid = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee",
            publicKey = "pk_test",
            sni = "www.cloudflare.com"
        )

        val settings = OrcaAppSettings(
            isFragmentEnabled = true,
            fragmentPackets = "1-3",
            isMultiHopEnabled = true,
            relayProfileId = relay.id
        )

        // Xray: proxy -> relay -> fragment
        val xrayRoot = JSONObject(ConfigBuilder.buildXrayConfig(exit, settings, relayProfile = relay))
        val xrayOutbounds = xrayRoot.getJSONArray("outbounds")
        val xrayProxy = xrayOutbounds.getJSONObject(0)
        val xrayRelay = xrayOutbounds.getJSONObject(1)

        assertEquals("proxy", xrayProxy.getString("tag"))
        assertEquals("relay", xrayProxy.getJSONObject("streamSettings").getJSONObject("sockopt").getString("dialerProxy"))
        assertEquals("relay", xrayRelay.getString("tag"))
        assertEquals("fragment", xrayRelay.getJSONObject("streamSettings").getJSONObject("sockopt").getString("dialerProxy"))

        // Sing-box: proxy detour -> relay
        val sbRoot = JSONObject(ConfigBuilder.buildSingBoxConfig(exit, settings, relayProfile = relay))
        val sbOutbounds = sbRoot.getJSONArray("outbounds")
        val sbProxy = sbOutbounds.getJSONObject(0)
        val sbRelay = sbOutbounds.getJSONObject(1)
        assertEquals("proxy", sbProxy.getString("tag"))
        assertEquals("relay", sbProxy.getString("detour"))
        assertEquals("relay", sbRelay.getString("tag"))
    }

    @Test
    fun testBuildXrayConfig_TunInboundStatsAndCustomDns() {
        val profile = Profile(
            id = "tun_test",
            name = "NL Reality",
            serverAddress = "198.51.100.77",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            security = SecurityType.REALITY,
            uuid = "11111111-1111-1111-1111-111111111111",
            publicKey = "pk_val",
            sni = "www.google.com"
        )
        val settings = OrcaAppSettings(
            routingPreference = RoutingPreference.BYPASS_IRAN,
            dnsProviderName = "AdGuard DNS",
            dnsPrimaryIp = "94.140.14.14",
            dnsDohUrl = "https://dns.adguard-dns.com/dns-query"
        )

        val root = JSONObject(
            ConfigBuilder.buildXrayConfig(
                profile = profile,
                settings = settings,
                includeTunInbound = true,
                includeLocalInbounds = true
            )
        )

        assertTrue(root.has("stats"))
        assertTrue(root.has("policy"))
        val inbounds = root.getJSONArray("inbounds")
        assertEquals(3, inbounds.length())
        val tunInbound = inbounds.getJSONObject(2)
        assertEquals("tun", tunInbound.getString("tag"))
        assertEquals("tun", tunInbound.getString("protocol"))
        assertEquals("xray0", tunInbound.getJSONObject("settings").getString("name"))

        // DNS servers must honor configured DoH URL and Primary IP
        val dnsServers = root.getJSONObject("dns").getJSONArray("servers")
        assertEquals("https://dns.adguard-dns.com/dns-query", dnsServers.getString(0))
        assertEquals("94.140.14.14", dnsServers.getString(1))

        // Inbound-free config for concurrent Libv2ray.measureOutboundDelay
        val testOnlyRoot = JSONObject(
            ConfigBuilder.buildXrayConfig(
                profile = profile,
                settings = settings,
                includeTunInbound = false,
                includeLocalInbounds = false
            )
        )
        assertEquals(0, testOnlyRoot.getJSONArray("inbounds").length())
    }

    @Test
    fun testBuildXrayConfig_Hysteria2AndWireGuard() {
        val hy2 = Profile(
            id = "hy2_1",
            name = "Hysteria2 Node",
            serverAddress = "198.51.100.80",
            serverPort = 443,
            protocol = ProtocolType.HYSTERIA2,
            password = "hy2-secret-pass",
            sni = "hy2.example.com"
        )
        val hyRoot = JSONObject(ConfigBuilder.buildXrayConfig(hy2, OrcaAppSettings()))
        val hyProxy = hyRoot.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("hysteria", hyProxy.getString("protocol"))
        assertEquals(2, hyProxy.getJSONObject("settings").getInt("version"))
        assertEquals(
            "hy2-secret-pass",
            hyProxy.getJSONObject("streamSettings").getJSONObject("hysteriaSettings").getString("auth")
        )

        val wg = Profile(
            id = "wg_1",
            name = "WireGuard Node",
            serverAddress = "198.51.100.90",
            serverPort = 51820,
            protocol = ProtocolType.WIREGUARD,
            privateKey = "privKey==",
            peerPublicKey = "pubKey==",
            localAddress = "10.0.0.2/32",
            mtu = 1280
        )
        val wgRoot = JSONObject(ConfigBuilder.buildXrayConfig(wg, OrcaAppSettings()))
        val wgProxy = wgRoot.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("wireguard", wgProxy.getString("protocol"))
        assertTrue(wgProxy.getJSONObject("settings").getBoolean("noKernelTun"))
        assertEquals(1280, wgProxy.getJSONObject("settings").getInt("mtu"))
    }

    @Test
    fun testBuildXrayConfig_DnsModuleHostsRouteOnlyFalseAndFlowSanitization() {
        val wsCdn = Profile(
            id = "ws_cdn",
            name = "CF WS",
            serverAddress = "vpn.example.org",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            transport = TransportType.WS,
            security = SecurityType.TLS,
            uuid = "11111111-2222-3333-4444-555555555555",
            flow = "xtls-rprx-vision", // Invalid on WS — must be stripped
            host = "cdn-edge.example.org",
            sni = "", // Must fall back to host before serverAddress
            path = "/ws"
        )
        val settings = OrcaAppSettings(routingPreference = RoutingPreference.BYPASS_IRAN)
        val json = ConfigBuilder.buildXrayConfig(
            profile = wsCdn,
            settings = settings,
            includeTunInbound = true,
            includeLocalInbounds = true,
            preResolvedHosts = mapOf("vpn.example.org" to listOf("104.16.1.1"))
        )
        val root = JSONObject(json)

        // 1. Sniffing routeOnly must be false on all inbounds
        val inbounds = root.getJSONArray("inbounds")
        for (i in 0 until inbounds.length()) {
            val sniffing = inbounds.getJSONObject(i).getJSONObject("sniffing")
            assertEquals(false, sniffing.getBoolean("routeOnly"))
        }

        // 2. VLESS flow must be stripped on WS transport, and tlsSettings.serverName must fall back to host
        val proxy = root.getJSONArray("outbounds").getJSONObject(0)
        val user = proxy.getJSONObject("settings").getJSONArray("vnext").getJSONObject(0)
            .getJSONArray("users").getJSONObject(0)
        assertTrue(!user.has("flow"))
        assertEquals(
            "cdn-edge.example.org",
            proxy.getJSONObject("streamSettings").getJSONObject("tlsSettings").getString("serverName")
        )

        // 3. DNS tag + hosts bootstrap
        val dns = root.getJSONObject("dns")
        assertEquals("dns-module", dns.getString("tag"))
        val hosts = dns.getJSONObject("hosts")
        assertTrue(hosts.has("dns.google"))
        assertEquals("104.16.1.1", hosts.getJSONArray("vpn.example.org").getString(0))

        // 4. Routing must map dns-module -> proxy and server domain -> direct
        val rules = root.getJSONObject("routing").getJSONArray("rules")
        var hasDnsModuleProxyRule = false
        var hasServerDirectBypass = false
        for (i in 0 until rules.length()) {
            val rule = rules.getJSONObject(i)
            val inboundTag = rule.optJSONArray("inboundTag")?.optString(0)
            if (inboundTag == "dns-module" && rule.optString("outboundTag") == "proxy") {
                hasDnsModuleProxyRule = true
            }
            if (inboundTag == "dns-module" && rule.optString("outboundTag") == "direct" && rule.has("domain")) {
                hasServerDirectBypass = true
            }
        }
        assertTrue(hasDnsModuleProxyRule)
        assertTrue(hasServerDirectBypass)
    }

    @Test
    fun testBuildXrayConfig_Hysteria2AlpnSalamanderAndFragmentSafety() {
        val hy2 = Profile(
            id = "hy2_sal",
            name = "Hy2 Salamander",
            serverAddress = "198.51.100.88",
            serverPort = 443,
            protocol = ProtocolType.HYSTERIA2,
            security = SecurityType.TLS,
            password = "auth-pw",
            sni = "hy.example.com",
            rawShareLink = "hy2://auth-pw@198.51.100.88:443?sni=hy.example.com&obfs=salamander&obfs-password=my-sal"
        )
        val settings = OrcaAppSettings(isFragmentEnabled = true)
        val root = JSONObject(ConfigBuilder.buildXrayConfig(hy2, settings))
        val outbounds = root.getJSONArray("outbounds")
        val proxy = outbounds.getJSONObject(0)
        val stream = proxy.getJSONObject("streamSettings")

        // Hysteria2 must default ALPN to ["h3"] and NOT attach TCP fragment dialerProxy
        assertEquals("h3", stream.getJSONObject("tlsSettings").getJSONArray("alpn").getString(0))
        assertTrue(!stream.getJSONObject("sockopt").has("dialerProxy"))

        // Salamander obfs must emit Xray v26 finalmask.udp
        val udpMask = stream.getJSONObject("finalmask").getJSONArray("udp").getJSONObject(0)
        assertEquals("salamander", udpMask.getString("type"))
        assertEquals("my-sal", udpMask.getJSONObject("settings").getString("password"))
    }

    @Test
    fun testBuildXrayConfig_XrayV26SchemaSafetyAndNoGeositeIrOrUnknownFields() {
        val vmess = Profile(
            id = "vm_1",
            name = "VMess Clean",
            serverAddress = "198.51.100.11",
            serverPort = 443,
            protocol = ProtocolType.VMESS,
            transport = TransportType.WS,
            security = SecurityType.TLS,
            uuid = "11111111-2222-3333-4444-555555555555",
            alterId = 0,
            fingerprint = "none"
        )
        val settings = OrcaAppSettings(
            routingPreference = RoutingPreference.BYPASS_IRAN,
            isFragmentEnabled = true,
            utlsFingerprint = "none"
        )
        val vmJson = ConfigBuilder.buildXrayConfig(vmess, settings)
        assertTrue(!vmJson.contains("\"geosite:ir\""))
        assertTrue(!vmJson.contains("\"alterId\""))
        assertTrue(!vmJson.contains("\"tcpNoDelay\""))
        assertTrue(vmJson.contains("\"geosite:category-ir\""))
        assertTrue(vmJson.contains("\"domain:ir\""))

        val vmRoot = JSONObject(vmJson)
        val tlsSettings = vmRoot.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("tlsSettings")
        assertTrue(!tlsSettings.has("fingerprint"))

        val ss = Profile(
            id = "ss_1",
            name = "SS Clean",
            serverAddress = "198.51.100.12",
            serverPort = 8388,
            protocol = ProtocolType.SHADOWSOCKS,
            cipherMethod = "aes-128-gcm",
            password = "secret"
        )
        val ssJson = ConfigBuilder.buildXrayConfig(ss, settings)
        assertTrue(!ssJson.contains("\"uot\""))

        val vlessNoneFlow = Profile(
            id = "vless_none_flow",
            name = "VLESS Flow None",
            serverAddress = "198.51.100.13",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            transport = TransportType.TCP,
            security = SecurityType.REALITY,
            uuid = "11111111-2222-3333-4444-555555555555",
            flow = "none",
            publicKey = "pbk123",
            fingerprint = "none",
            rawShareLink = "vless://11111111-2222-3333-4444-555555555555@198.51.100.13:443?security=reality&pbk=pbk123&flow=none&fp=none#FlowNone"
        )
        val vlessRoot = JSONObject(ConfigBuilder.buildXrayConfig(vlessNoneFlow, settings))
        val vlessProxy = vlessRoot.getJSONArray("outbounds").getJSONObject(0)
        val vlessUser = vlessProxy.getJSONObject("settings").getJSONArray("vnext")
            .getJSONObject(0).getJSONArray("users").getJSONObject(0)
        assertTrue(!vlessUser.has("flow"))
        assertEquals(
            "chrome",
            vlessProxy.getJSONObject("streamSettings").getJSONObject("realitySettings").getString("fingerprint")
        )
    }

    @Test
    fun testBuildXrayConfig_WireGuardIpv6AndTcpHttpHeaderObfuscation() {
        val wg6 = Profile(
            id = "wg_v6",
            name = "WG IPv6",
            serverAddress = "2001:db8::1",
            serverPort = 51820,
            protocol = ProtocolType.WIREGUARD,
            privateKey = "privKey==",
            peerPublicKey = "pubKey=="
        )
        val wgRoot = JSONObject(ConfigBuilder.buildXrayConfig(wg6, OrcaAppSettings()))
        val endpoint = wgRoot.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("settings").getJSONArray("peers").getJSONObject(0)
            .getString("endpoint")
        assertEquals("[2001:db8::1]:51820", endpoint)

        val tcpHttp = Profile(
            id = "vless_http",
            name = "VLESS HTTP Obfs",
            serverAddress = "198.51.100.20",
            serverPort = 80,
            protocol = ProtocolType.VLESS,
            transport = TransportType.TCP,
            security = SecurityType.NONE,
            uuid = "11111111-2222-3333-4444-555555555555",
            host = "speedtest.net",
            path = "/download",
            rawShareLink = "vless://11111111-2222-3333-4444-555555555555@198.51.100.20:80?type=tcp&headerType=http&host=speedtest.net&path=%2Fdownload#HttpObfs"
        )
        val httpRoot = JSONObject(ConfigBuilder.buildXrayConfig(tcpHttp, OrcaAppSettings()))
        val tcpHeader = httpRoot.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("tcpSettings").getJSONObject("header")
        assertEquals("http", tcpHeader.getString("type"))
        assertEquals(
            "speedtest.net",
            tcpHeader.getJSONObject("request").getJSONObject("headers").getJSONArray("Host").getString(0)
        )
    }

    @Test
    fun testDelayConfigHasNoGeoRulesAndCdnDefaultsAreCorrect() {
        val wsCdn = Profile(
            id = "cdn_ws_zero_geo",
            name = "CDN WS",
            serverAddress = "cdn-node.example.com",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            transport = TransportType.WS,
            security = SecurityType.TLS,
            uuid = "11111111-2222-3333-4444-555555555555",
            host = "worker.example.com",
            path = "ws?ed=2048"
        )

        // 1. Delay test config must have 0 inbounds and zero geoip:/geosite: references
        val delayJson = ConfigBuilder.buildDelayTestConfig(wsCdn, OrcaAppSettings())
        assertTrue(!delayJson.contains("geoip:", ignoreCase = true))
        assertTrue(!delayJson.contains("geosite:", ignoreCase = true))
        val delayRoot = JSONObject(delayJson)
        assertEquals(0, delayRoot.getJSONArray("inbounds").length())

        // 2. Full Xray config for WS+TLS without explicit ALPN must emit ["http/1.1"] and normalized path
        val fullRoot = JSONObject(ConfigBuilder.buildXrayConfig(wsCdn, OrcaAppSettings()))
        val proxyStream = fullRoot.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        assertEquals("http/1.1", proxyStream.getJSONObject("tlsSettings").getJSONArray("alpn").getString(0))
        assertEquals("/ws?ed=2048", proxyStream.getJSONObject("wsSettings").getString("path"))
        assertEquals("worker.example.com", proxyStream.getJSONObject("wsSettings").getJSONObject("headers").getString("Host"))

        // 3. Poisoned ISP DNS check (10.10.34.x, 0.0.0.0, ::1)
        assertTrue(ConfigBuilder.isPoisonedOrInvalidResolution("10.10.34.34", "example.com"))
        assertTrue(ConfigBuilder.isPoisonedOrInvalidResolution("0.0.0.0", "example.com"))
        assertTrue(ConfigBuilder.isPoisonedOrInvalidResolution("::1", "example.com"))
        assertTrue(!ConfigBuilder.isPoisonedOrInvalidResolution("104.16.132.229", "example.com"))

        // 4. gRPC multiMode & XHTTP extra JSON
        val xhttpProfile = Profile(
            id = "xhttp_1",
            name = "XHTTP CDN",
            serverAddress = "198.51.100.30",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            transport = TransportType.SPLIT_HTTP,
            security = SecurityType.TLS,
            uuid = "11111111-2222-3333-4444-555555555555",
            host = "edge.example.com",
            path = "/xhttp",
            rawShareLink = "vless://11111111-2222-3333-4444-555555555555@198.51.100.30:443?type=xhttp&security=tls&mode=packet-up&host=edge.example.com&path=%2Fxhttp&extra=%7B%22scMaxEachPostBytes%22%3A1000000%7D#XHTTP"
        )
        val xhttpRoot = JSONObject(ConfigBuilder.buildXrayConfig(xhttpProfile, OrcaAppSettings()))
        val splithttp = xhttpRoot.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("splithttpSettings")
        assertEquals("packet-up", splithttp.getString("mode"))
        assertEquals(1000000, splithttp.getJSONObject("extra").getInt("scMaxEachPostBytes"))
    }

    @Test
    fun testProtocolFixes_TcpTlsNoForcedAlpn_RealityHostAndAuthority_AndCustomRules() {
        // 1. Plain TCP + TLS without explicit alpn= must NOT force ["h2", "http/1.1"]
        val tcpTls = Profile(
            id = "tcp_tls_1",
            name = "Plain TCP TLS",
            serverAddress = "tcp.example.com",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            transport = TransportType.TCP,
            security = SecurityType.TLS,
            uuid = "11111111-2222-3333-4444-555555555555",
            sni = "tcp.example.com",
            fingerprint = ""
        )
        val settings = OrcaAppSettings(
            utlsFingerprint = "safari",
            routingPreference = RoutingPreference.CUSTOM,
            customDirectRules = setOf("snapp.ir", "185.143.232.0/22", "geosite:category-ir"),
            customProxyRules = setOf("full:gemini.google.com"),
            customBlockRules = setOf("geosite:category-ads-all")
        )
        val tcpRoot = JSONObject(ConfigBuilder.buildXrayConfig(tcpTls, settings))
        val tcpProxyStream = tcpRoot.getJSONArray("outbounds").getJSONObject(0).getJSONObject("streamSettings")
        val tcpTlsSettings = tcpProxyStream.getJSONObject("tlsSettings")
        assertTrue(!tcpTlsSettings.has("alpn"))
        assertEquals("safari", tcpTlsSettings.getString("fingerprint"))
        assertEquals("UseIPv4", tcpProxyStream.getJSONObject("sockopt").getString("domainStrategy"))

        // 2. Delay test config for unresolved domain must emit dns-bootstrap -> direct and DoH first
        val delayRoot = JSONObject(ConfigBuilder.buildDelayTestConfig(tcpTls, settings))
        val delayRules = delayRoot.getJSONObject("routing").getJSONArray("rules")
        val bootstrapFound = (0 until delayRules.length()).any { idx ->
            val r = delayRules.getJSONObject(idx)
            r.optString("outboundTag") == "direct" &&
                r.optJSONArray("inboundTag")?.toString()?.contains("dns-bootstrap") == true
        }
        assertTrue(bootstrapFound)
        val delayDnsServers = delayRoot.getJSONObject("dns").getJSONArray("servers")
        assertTrue(delayDnsServers.getString(1).startsWith("https://"))

        // 3. gRPC REALITY must NOT inject serverAddress/sni as fake grpc authority
        val grpcReality = Profile(
            id = "grpc_real",
            name = "gRPC Reality",
            serverAddress = "203.0.113.50",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            transport = TransportType.GRPC,
            security = SecurityType.REALITY,
            uuid = "11111111-2222-3333-4444-555555555555",
            publicKey = "pbk_val",
            sni = "www.apple.com",
            serviceName = "grpc-svc"
        )
        val grpcRoot = JSONObject(ConfigBuilder.buildXrayConfig(grpcReality, settings))
        val grpcObj = grpcRoot.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("grpcSettings")
        assertTrue(!grpcObj.has("authority"))

        // 4. SplitHTTP/XHTTP over REALITY without explicit host= must NOT copy camouflage sni into splithttpSettings.host
        val xhttpReality = Profile(
            id = "xhttp_real",
            name = "XHTTP Reality",
            serverAddress = "203.0.113.51",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            transport = TransportType.SPLIT_HTTP,
            security = SecurityType.REALITY,
            uuid = "11111111-2222-3333-4444-555555555555",
            publicKey = "pbk_val",
            sni = "www.google.com",
            path = "/xh"
        )
        val xhRoot = JSONObject(ConfigBuilder.buildXrayConfig(xhttpReality, settings))
        val xhObj = xhRoot.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("splithttpSettings")
        assertTrue(!xhObj.has("host"))

        // 5. Custom Block / Proxy / Direct routing rules must be emitted in priority order
        val rules = tcpRoot.getJSONObject("routing").getJSONArray("rules")
        val ruleList = (0 until rules.length()).map { rules.getJSONObject(it) }
        val blockIdx = ruleList.indexOfFirst {
            it.optString("outboundTag") == "block" &&
                it.optJSONArray("domain")?.toString()?.contains("geosite:category-ads-all") == true
        }
        val proxyIdx = ruleList.indexOfFirst {
            it.optString("outboundTag") == "proxy" &&
                it.optJSONArray("domain")?.toString()?.contains("full:gemini.google.com") == true
        }
        val directDomainIdx = ruleList.indexOfFirst {
            it.optString("outboundTag") == "direct" &&
                it.optJSONArray("domain")?.toString()?.contains("domain:snapp.ir") == true
        }
        val directIpIdx = ruleList.indexOfFirst { obj ->
            obj.optString("outboundTag") == "direct" &&
                obj.optJSONArray("ip")?.let { arr ->
                    (0 until arr.length()).any { k -> arr.optString(k) == "185.143.232.0/22" }
                } == true
        }
        assertTrue(blockIdx >= 0)
        assertTrue(proxyIdx > blockIdx)
        assertTrue(directDomainIdx > proxyIdx)
        assertTrue(directIpIdx > proxyIdx)
    }

    @Test
    fun testMuxCompatibilityAndGamingModeKeepAlive() {
        // 1. Compatible VMess + WS + TLS with Mux + Gaming Mode enabled
        val vmessWs = Profile(
            id = "vm_mux",
            name = "VMess Mux",
            serverAddress = "198.51.100.40",
            serverPort = 443,
            protocol = ProtocolType.VMESS,
            transport = TransportType.WS,
            security = SecurityType.TLS,
            uuid = "11111111-2222-3333-4444-555555555555",
            sni = "cdn.example.com"
        )
        val settings = OrcaAppSettings(
            isMuxEnabled = true,
            muxConcurrency = 12,
            isGamingModeEnabled = true
        )
        val vmJson = ConfigBuilder.buildXrayConfig(vmessWs, settings)
        assertTrue(!vmJson.contains("\"tcpNoDelay\""))

        val vmRoot = JSONObject(vmJson)
        val vmProxy = vmRoot.getJSONArray("outbounds").getJSONObject(0)
        val muxObj = vmProxy.getJSONObject("mux")
        assertTrue(muxObj.getBoolean("enabled"))
        assertEquals(12, muxObj.getInt("concurrency"))
        assertEquals(16, muxObj.getInt("xudpConcurrency"))
        assertEquals("reject", muxObj.getString("xudpProxyUDP443"))

        val sockopt = vmProxy.getJSONObject("streamSettings").getJSONObject("sockopt")
        assertEquals(30, sockopt.getInt("tcpKeepAliveIdle"))
        assertEquals(15, sockopt.getInt("tcpKeepAliveInterval"))
        assertEquals(10000, sockopt.getInt("tcpUserTimeout"))

        val vmDirect = vmRoot.getJSONArray("outbounds").getJSONObject(1)
        assertEquals("direct", vmDirect.getString("tag"))
        assertEquals(150, vmDirect.getJSONObject("streamSettings").getJSONObject("sockopt").getJSONObject("happyEyeballs").getInt("tryDelayMs"))

        val level8 = vmRoot.getJSONObject("policy").getJSONObject("levels").getJSONObject("8")
        assertEquals(8, level8.getInt("handshake"))

        // Delay test config must NOT enable mux
        val delayRoot = JSONObject(ConfigBuilder.buildDelayTestConfig(vmessWs, settings))
        val delayProxy = delayRoot.getJSONArray("outbounds").getJSONObject(0)
        assertTrue(!delayProxy.has("mux"))

        // 2. Incompatible transports/protocols must suppress mux even when isMuxEnabled = true
        val realityVless = Profile(
            id = "vless_real_nomux",
            name = "Reality NoMux",
            serverAddress = "198.51.100.41",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            transport = TransportType.TCP,
            security = SecurityType.REALITY,
            uuid = "11111111-2222-3333-4444-555555555555",
            publicKey = "pk_test",
            sni = "www.google.com"
        )
        val realRoot = JSONObject(ConfigBuilder.buildXrayConfig(realityVless, settings))
        assertTrue(!realRoot.getJSONArray("outbounds").getJSONObject(0).has("mux"))

        val xhttpVless = vmessWs.copy(id = "vless_xhttp_nomux", protocol = ProtocolType.VLESS, transport = TransportType.SPLIT_HTTP)
        val xhRoot = JSONObject(ConfigBuilder.buildXrayConfig(xhttpVless, settings))
        assertTrue(!xhRoot.getJSONArray("outbounds").getJSONObject(0).has("mux"))
    }

    @Test
    fun testGeoMissingSafety_AdBlock_RouteSimulator_AndDelayTestNoFragment() {
        val vless = Profile(
            id = "p_geo_ad",
            name = "Geo & Ad Test",
            serverAddress = "cdn.example.com",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            transport = TransportType.GRPC,
            security = SecurityType.TLS,
            uuid = "11111111-2222-3333-4444-555555555555",
            serviceName = "grpc-svc"
        )
        val settings = OrcaAppSettings(
            routingPreference = RoutingPreference.BYPASS_IRAN,
            isAdBlockEnabled = true,
            blockQuic = true,
            isFragmentEnabled = true,
            customDirectRules = setOf("snapp.ir", "geosite:category-ir"),
            customProxyRules = setOf("full:gemini.google.com"),
            customBlockRules = setOf("ads.custom.test", "geosite:category-ads-all")
        )

        // 1. When hasGeoAssets = false, ZERO geoip: / geosite: tokens remain, while domain:ir and literal rules stay
        val safeJson = ConfigBuilder.buildXrayConfig(vless, settings, hasGeoAssets = false)
        assertTrue(!safeJson.contains("geoip:", ignoreCase = true))
        assertTrue(!safeJson.contains("geosite:", ignoreCase = true))
        assertTrue(safeJson.contains("domain:ir"))
        assertTrue(safeJson.contains("domain:doubleclick.net"))
        assertTrue(safeJson.contains("domain:ads.custom.test"))

        // 2. When hasGeoAssets = true, AdBlock emits geosite:category-ads-all and BYPASS_IRAN doesn't duplicate customDirectRules
        val fullJson = ConfigBuilder.buildXrayConfig(vless, settings, hasGeoAssets = true)
        assertTrue(fullJson.contains("geosite:category-ads-all"))
        val fullRules = JSONObject(fullJson).getJSONObject("routing").getJSONArray("rules")
        val snappOccurrences = (0 until fullRules.length()).count { idx ->
            val r = fullRules.getJSONObject(idx)
            r.optString("outboundTag") == "direct" &&
                r.optJSONArray("domain")?.toString()?.contains("domain:snapp.ir") == true
        }
        assertEquals(1, snappOccurrences)

        // 3. Delay test with allowFragment = false must suppress fragment outbound
        val noFragDelayJson = ConfigBuilder.buildDelayTestConfig(vless, settings, allowFragment = false)
        val noFragDelayRoot = JSONObject(noFragDelayJson)
        assertTrue(noFragDelayRoot.has("policy"))
        assertTrue(noFragDelayRoot.getJSONObject("dns").getJSONObject("hosts").has("one.one.one.one"))
        val noFragOutbounds = noFragDelayRoot.getJSONArray("outbounds")
        assertTrue((0 until noFragOutbounds.length()).none { noFragOutbounds.getJSONObject(it).getString("tag") == "fragment" })

        // 4. Route Inspector / Simulator accuracy
        assertEquals(
            com.example.core.config.RouteDecision.DIRECT,
            ConfigBuilder.evaluateTrafficRoute("snapp.ir", settings).decision
        )
        assertEquals(
            com.example.core.config.RouteDecision.DIRECT,
            ConfigBuilder.evaluateTrafficRoute("192.168.1.10", settings).decision
        )
        assertEquals(
            com.example.core.config.RouteDecision.BLOCK,
            ConfigBuilder.evaluateTrafficRoute("doubleclick.net", settings).decision
        )
        assertEquals(
            com.example.core.config.RouteDecision.BLOCK,
            ConfigBuilder.evaluateTrafficRoute("youtube.com", settings, isUdp443 = true).decision
        )
        assertEquals(
            com.example.core.config.RouteDecision.PROXY,
            ConfigBuilder.evaluateTrafficRoute("gemini.google.com", settings).decision
        )

        // 5. VMess gRPC multiMode preserved via kcpHeaderType
        val vmessGrpcMulti = Profile(
            id = "vm_grpc_multi",
            name = "VMess gRPC Multi",
            serverAddress = "198.51.100.70",
            serverPort = 443,
            protocol = ProtocolType.VMESS,
            transport = TransportType.GRPC,
            security = SecurityType.TLS,
            uuid = "11111111-2222-3333-4444-555555555555",
            serviceName = "grpc-multi",
            kcpHeaderType = "multi"
        )
        val vmGrpcRoot = JSONObject(ConfigBuilder.buildXrayConfig(vmessGrpcMulti, OrcaAppSettings()))
        val grpcSettings = vmGrpcRoot.getJSONArray("outbounds").getJSONObject(0)
            .getJSONObject("streamSettings").getJSONObject("grpcSettings")
        assertTrue(grpcSettings.getBoolean("multiMode"))
    }
}
