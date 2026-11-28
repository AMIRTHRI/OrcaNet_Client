package com.example

import com.example.core.config.ConfigBuilder
import com.example.core.xray.XrayCoreBridge
import com.example.core.xray.XrayState
import com.example.core.xray.XrayTrafficStats
import com.example.data.preferences.OrcaAppSettings
import com.example.model.Profile
import com.example.model.ProtocolType
import com.example.service.xray.XrayServiceManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class XrayServiceLayerTest {

    @Test
    fun testXrayCoreBridge_lifecycleAndStats() {
        val testConfig = """
            {
              "log": { "loglevel": "warning" },
              "outbounds": [{ "protocol": "freedom", "tag": "direct" }]
            }
        """.trimIndent()

        // 1. Register socket protector
        var protectedFd = -1
        XrayCoreBridge.registerSocketProtector { fd ->
            protectedFd = fd
            true
        }
        val isProtected = XrayCoreBridge.protectSocket(42)
        assertTrue(isProtected)
        assertEquals(42, protectedFd)

        // 2. Start core
        val startResult = XrayCoreBridge.startCore(testConfig)
        assertTrue(startResult.isSuccess)
        assertTrue(XrayCoreBridge.isRunning())

        // 3. Query stats
        val stats = XrayCoreBridge.queryTrafficStats()
        assertNotNull(stats)
        assertTrue(stats.uplinkBytes >= 0)
        assertTrue(stats.downlinkBytes >= 0)

        // 4. Version
        val version = XrayCoreBridge.getVersion()
        assertTrue(version.contains("Xray-core"))

        // 5. Stop core
        val stopResult = XrayCoreBridge.stopCore()
        assertTrue(stopResult.isSuccess)
        assertFalse(XrayCoreBridge.isRunning())
    }

    @Test
    fun testXrayServiceManager_configValidation() {
        val validConfig = """
            {
              "outbounds": [{ "protocol": "vless", "tag": "proxy" }]
            }
        """.trimIndent()

        val invalidConfig = """
            {
              "inbounds": []
            }
        """.trimIndent()

        assertTrue(XrayServiceManager.testConfig(validConfig).isSuccess)
        assertTrue(XrayServiceManager.testConfig(invalidConfig).isFailure)
        assertTrue(XrayServiceManager.testConfig("invalid json").isFailure)
    }

    @Test
    fun testXrayServiceManager_proxyLifecycle() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val profile = Profile(
            id = "test_profile_1",
            name = "Test VLESS Node",
            serverAddress = "127.0.0.1",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            uuid = "a1b2c3d4-e5f6-7a8b-9c0d-1e2f3a4b5c6d"
        )
        val settings = OrcaAppSettings()

        // Initial state
        assertEquals(XrayState.STOPPED, XrayServiceManager.state.value)

        // Start proxy
        val startResult = XrayServiceManager.startProxy(
            context = context,
            profile = profile,
            settings = settings,
            socketProtector = { true }
        )
        assertTrue(startResult.isSuccess)
        assertEquals(XrayState.CONNECTED, XrayServiceManager.state.value)
        assertEquals(profile, XrayServiceManager.activeProfile.value)
        assertNotNull(XrayServiceManager.activeConfigJson.value)

        // Stats formatters
        val formattedStats = XrayTrafficStats(
            uplinkBytes = 2048,
            downlinkBytes = 1048576,
            uplinkSpeedBps = 8000,
            downlinkSpeedBps = 16000000
        )
        assertEquals("2.0 KB", formattedStats.formattedTotalUpload)
        assertEquals("1.0 MB", formattedStats.formattedTotalDownload)

        // Stop proxy
        val stopResult = XrayServiceManager.stopProxy()
        assertTrue(stopResult.isSuccess)
        assertEquals(XrayState.STOPPED, XrayServiceManager.state.value)
    }

    @Test
    fun testParseTrafficStatsDelta_parsesLibv2rayFormat() {
        val raw = "proxy,uplink,1500;proxy,downlink,6200;direct,uplink,300;dns-out,uplink,999;"
        val (up, down) = XrayCoreBridge.parseTrafficStatsDelta(raw)
        assertEquals(1800L, up)
        assertEquals(6200L, down)
        assertEquals(0L to 0L, XrayCoreBridge.parseTrafficStatsDelta(""))
    }

    @Test
    fun testXrayServiceManager_validateProfileErrors() {
        val noHost = Profile(
            id = "1",
            name = "Bad",
            serverAddress = "",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            uuid = "u"
        )
        assertTrue(XrayServiceManager.validateProfile(noHost).isFailure)

        val badPort = Profile(
            id = "2",
            name = "BadPort",
            serverAddress = "1.1.1.1",
            serverPort = 70000,
            protocol = ProtocolType.VLESS,
            uuid = "u"
        )
        assertTrue(XrayServiceManager.validateProfile(badPort).isFailure)

        val noRealityKey = Profile(
            id = "3",
            name = "NoPbk",
            serverAddress = "1.1.1.1",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            security = com.example.model.SecurityType.REALITY,
            uuid = "11111111-1111-1111-1111-111111111111",
            publicKey = ""
        )
        assertTrue(XrayServiceManager.validateProfile(noRealityKey).isFailure)

        val publicPlainVless = Profile(
            id = "4",
            name = "PublicPlainVless",
            serverAddress = "cdn.example.com",
            serverPort = 80,
            protocol = ProtocolType.VLESS,
            security = com.example.model.SecurityType.NONE,
            uuid = "11111111-1111-1111-1111-111111111111"
        )
        assertTrue(XrayServiceManager.validateProfile(publicPlainVless).isSuccess)

        val privatePlainVless = publicPlainVless.copy(
            id = "5",
            serverAddress = "192.168.1.10"
        )
        assertTrue(XrayServiceManager.validateProfile(privatePlainVless).isSuccess)

        val publicTlsVless = publicPlainVless.copy(
            id = "6",
            serverPort = 443,
            security = com.example.model.SecurityType.TLS
        )
        assertTrue(XrayServiceManager.validateProfile(publicTlsVless).isSuccess)

        val publicEncryptedVless = publicPlainVless.copy(
            id = "7",
            rawShareLink = "vless://11111111-1111-1111-1111-111111111111@cdn.example.com:80?type=ws&encryption=mlkem768x25519plus#Enc"
        )
        assertTrue(XrayServiceManager.validateProfile(publicEncryptedVless).isSuccess)
    }

    @Test
    fun testBuildXudpBaseKey_decodesToExactly32BytesRawUrlBase64() {
        val key = XrayCoreBridge.buildXudpBaseKey("com.aistudio.orcaclient.nkpq:22120RN86G")
        assertEquals(43, key.length)
        assertFalse(key.contains("="))
        assertFalse(key.contains("+"))
        assertFalse(key.contains("/"))

        val decoded = android.util.Base64.decode(
            key,
            android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING
        )
        assertEquals(32, decoded.size)
    }

    @Test
    fun testShareLinkParser_vlessTlsFallbackAndEncryptionConfig() {
        val tlsFallback = com.example.data.parser.ShareLinkParser.parse(
            "vless://11111111-1111-1111-1111-111111111111@cdn.example.com:443?type=ws&tls=1&sni=cdn.example.com#TlsFallback"
        ).firstOrNull()
        assertNotNull(tlsFallback)
        assertEquals(com.example.model.SecurityType.TLS, tlsFallback!!.security)

        val vlessEncrypted = com.example.data.parser.ShareLinkParser.parse(
            "vless://11111111-1111-1111-1111-111111111111@cdn.example.com:80?type=ws&encryption=mlkem768x25519plus#Encrypted"
        ).firstOrNull()
        assertNotNull(vlessEncrypted)
        val builtJson = ConfigBuilder.buildXrayConfig(vlessEncrypted!!, OrcaAppSettings())
        assertTrue(builtJson.contains("\"encryption\": \"mlkem768x25519plus\""))
    }

    @Test
    fun testXrayServiceManager_deepTestConfigAcrossProtocolsAndErrors() {
        val settings = OrcaAppSettings()
        val sampleProfiles = listOf(
            Profile(
                id = "p_vless",
                name = "VLESS Reality",
                serverAddress = "1.1.1.1",
                serverPort = 443,
                protocol = ProtocolType.VLESS,
                security = com.example.model.SecurityType.REALITY,
                uuid = "11111111-1111-1111-1111-111111111111",
                publicKey = "testPublicKey123",
                sni = "www.google.com"
            ),
            Profile(
                id = "p_vmess",
                name = "VMess WS",
                serverAddress = "example.com",
                serverPort = 443,
                protocol = ProtocolType.VMESS,
                security = com.example.model.SecurityType.TLS,
                uuid = "11111111-1111-1111-1111-111111111111"
            ),
            Profile(
                id = "p_trojan",
                name = "Trojan",
                serverAddress = "example.com",
                serverPort = 443,
                protocol = ProtocolType.TROJAN,
                security = com.example.model.SecurityType.TLS,
                password = "secret"
            ),
            Profile(
                id = "p_ss",
                name = "Shadowsocks",
                serverAddress = "example.com",
                serverPort = 8388,
                protocol = ProtocolType.SHADOWSOCKS,
                password = "secret"
            ),
            Profile(
                id = "p_hy2",
                name = "Hysteria2",
                serverAddress = "example.com",
                serverPort = 443,
                protocol = ProtocolType.HYSTERIA2,
                password = "hy2-password"
            ),
            Profile(
                id = "p_wg",
                name = "WireGuard",
                serverAddress = "1.2.3.4",
                serverPort = 51820,
                protocol = ProtocolType.WIREGUARD,
                privateKey = "privKey==",
                peerPublicKey = "pubKey=="
            ),
            Profile(
                id = "p_socks",
                name = "SOCKS",
                serverAddress = "10.0.0.2",
                serverPort = 1080,
                protocol = ProtocolType.SOCKS
            )
        )

        sampleProfiles.forEach { profile ->
            val json = ConfigBuilder.buildXrayConfig(profile, settings)
            val result = XrayServiceManager.testConfig(json)
            assertTrue("Expected valid config for ${profile.protocol}: ${result.exceptionOrNull()?.message}", result.isSuccess)
        }

        // Invalid inbound port
        assertTrue(
            XrayServiceManager.testConfig(
                """{"inbounds":[{"port":70000,"protocol":"socks"}],"outbounds":[{"protocol":"freedom","tag":"direct"}]}"""
            ).isFailure
        )
        // Missing REALITY publicKey
        assertTrue(
            XrayServiceManager.testConfig(
                """{"outbounds":[{"protocol":"vless","tag":"proxy","streamSettings":{"security":"reality","realitySettings":{"publicKey":""}}}]}"""
            ).isFailure
        )
        // Missing Hysteria2 auth
        assertTrue(
            XrayServiceManager.testConfig(
                """{"outbounds":[{"protocol":"hysteria","tag":"proxy","settings":{"address":"1.1.1.1","port":443},"streamSettings":{"hysteriaSettings":{"auth":""}}}]}"""
            ).isFailure
        )
        // Missing WireGuard secretKey/peers
        assertTrue(
            XrayServiceManager.testConfig(
                """{"outbounds":[{"protocol":"wireguard","tag":"proxy","settings":{"secretKey":"","peers":[]}}]}"""
            ).isFailure
        )
        // Malformed routing rule missing outboundTag
        assertTrue(
            XrayServiceManager.testConfig(
                """{"outbounds":[{"protocol":"freedom","tag":"direct"}],"routing":{"rules":[{"type":"field"}]}}"""
            ).isFailure
        )
    }

    @Test
    fun testXrayServiceManager_runCoreSelfTest() = runTest {
        val context = RuntimeEnvironment.getApplication()

        // 1. No active profile -> baseline schema passes cleanly, overallPassed = true
        val noProfileReport = XrayServiceManager.runCoreSelfTest(context = context, activeProfile = null)
        assertTrue(noProfileReport.overallPassed)
        assertEquals(5, noProfileReport.checks.size)
        assertEquals(XrayServiceManager.CoreTestStatus.PASSED, noProfileReport.checks.first { it.id == "baseline_schema" }.status)
        assertEquals(XrayServiceManager.CoreTestStatus.WARNING, noProfileReport.checks.first { it.id == "active_config" }.status)

        // 2. Valid active VLESS profile -> active_config PASSED
        val validProfile = Profile(
            id = "self_test_vless",
            name = "SelfTest VLESS",
            serverAddress = "127.0.0.1",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            uuid = "11111111-1111-1111-1111-111111111111"
        )
        val validReport = XrayServiceManager.runCoreSelfTest(context = context, activeProfile = validProfile)
        assertEquals(XrayServiceManager.CoreTestStatus.PASSED, validReport.checks.first { it.id == "active_config" }.status)

        // 3. Invalid active profile -> active_config FAILED -> overallPassed == false
        val brokenProfile = validProfile.copy(id = "self_test_broken", serverAddress = "")
        val brokenReport = XrayServiceManager.runCoreSelfTest(context = context, activeProfile = brokenProfile)
        assertFalse(brokenReport.overallPassed)
        assertEquals(XrayServiceManager.CoreTestStatus.FAILED, brokenReport.checks.first { it.id == "active_config" }.status)
    }

    @Test
    fun testXrayCoreBridge_clearSocketProtectors() {
        var protectorInvoked = false
        XrayCoreBridge.registerSocketProtector {
            protectorInvoked = true
            false
        }
        assertFalse(XrayCoreBridge.protectSocket(11))
        assertTrue(protectorInvoked)

        protectorInvoked = false
        XrayCoreBridge.clearSocketProtectors()
        // When cleared, previously held protector lambda/service reference is released
        assertTrue(XrayCoreBridge.protectSocket(11))
        assertFalse(protectorInvoked)
    }

    @Test
    fun testXrayServiceManager_eofDetectionAndDiagnosticHints() {
        assertTrue(XrayServiceManager.isEofOrProbeBlockedError("""Get "https://www.gstatic.com/generate_204": EOF"""))
        assertTrue(XrayServiceManager.isEofOrProbeBlockedError("io: read/write on closed pipe"))
        assertFalse(XrayServiceManager.isEofOrProbeBlockedError("Invalid UUID"))

        val grpcTls = Profile(
            id = "grpc_eof",
            name = "TryCF gRPC",
            serverAddress = "edge.trycloudflare.com",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            transport = com.example.model.TransportType.GRPC,
            security = com.example.model.SecurityType.TLS,
            uuid = "11111111-1111-1111-1111-111111111111"
        )
        val fragHint = XrayServiceManager.buildDiagnosticHint(
            errorMessage = "EOF",
            profile = grpcTls,
            settings = OrcaAppSettings(isFragmentEnabled = true),
            fragmentBypassWorked = true
        )
        assertTrue(fragHint.orEmpty().contains("Fragment"))

        val cdnHint = XrayServiceManager.buildDiagnosticHint(
            errorMessage = """Get "https://www.gstatic.com/generate_204": EOF""",
            profile = grpcTls,
            settings = OrcaAppSettings(isFragmentEnabled = false),
            fragmentBypassWorked = false
        )
        assertTrue(cdnHint.orEmpty().contains("Cloudflare 204"))
    }
}
