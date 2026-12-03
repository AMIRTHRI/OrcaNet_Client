package com.example

import com.example.data.parser.ShareLinkParser
import com.example.model.ProtocolType
import com.example.model.SecurityType
import com.example.model.TransportType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ShareLinkParserTest {

    @Test
    fun testParseVlessReality() {
        val link = "vless://7f5241f3-3a6d-4952-ba64-586745103a89@198.51.100.1:443?security=reality&sni=yahoo.com&pbk=1q2w3e4r5t6y7u8i9o0p&sid=1234abcd&fp=chrome&type=grpc&serviceName=my-grpc&flow=xtls-rprx-vision#%D8%B3%D8%B1%D9%88%D8%B1%20%D9%81%D8%B1%D8%A7%D9%86%DA%A9%D9%81%D9%88%D8%B1%D8%AA%20%F0%9F%87%A9%F0%9F%87%AA"
        val profile = ShareLinkParser.parseSingleLink(link)

        assertNotNull(profile)
        assertEquals(ProtocolType.VLESS, profile?.protocol)
        assertEquals("198.51.100.1", profile?.serverAddress)
        assertEquals(443, profile?.serverPort)
        assertEquals("7f5241f3-3a6d-4952-ba64-586745103a89", profile?.uuid)
        assertEquals(SecurityType.REALITY, profile?.security)
        assertEquals(TransportType.GRPC, profile?.transport)
        assertEquals("yahoo.com", profile?.sni)
        assertEquals("1q2w3e4r5t6y7u8i9o0p", profile?.publicKey)
        assertEquals("1234abcd", profile?.shortId)
        assertEquals("xtls-rprx-vision", profile?.flow)
        assertEquals("my-grpc", profile?.serviceName)
        assertEquals("سرور فرانکفورت 🇩🇪", profile?.name)
    }

    @Test
    fun testParseVmessBase64() {
        val sampleJson = org.json.JSONObject().apply {
            put("v", "2")
            put("ps", "VMess US 🇺🇸")
            put("add", "198.51.100.2")
            put("port", 443)
            put("id", "f2915a9d-2f41-4040-9aa2-6fa79fe1a3c9")
            put("aid", 0)
            put("scy", "auto")
            put("net", "ws")
            put("type", "none")
            put("host", "example.com")
            put("path", "/vmess-ws")
            put("tls", "tls")
        }
        val encoded = android.util.Base64.encodeToString(sampleJson.toString().toByteArray(java.nio.charset.StandardCharsets.UTF_8), android.util.Base64.NO_WRAP)
        val link = "vmess://$encoded"
        val profile = ShareLinkParser.parseSingleLink(link)

        assertNotNull(profile)
        assertEquals(ProtocolType.VMESS, profile?.protocol)
        assertEquals("198.51.100.2", profile?.serverAddress)
        assertEquals(443, profile?.serverPort)
        assertEquals("f2915a9d-2f41-4040-9aa2-6fa79fe1a3c9", profile?.uuid)
        assertEquals(SecurityType.TLS, profile?.security)
        assertEquals(TransportType.WS, profile?.transport)
        assertEquals("VMess US 🇺🇸", profile?.name)
    }

    @Test
    fun testParseTrojanWs() {
        val link = "trojan://secretpassword123@198.51.100.3:443?security=tls&sni=my-sni.com&type=ws&path=%2Ftrojan-path#Helsinki%20Trojan"
        val profile = ShareLinkParser.parseSingleLink(link)

        assertNotNull(profile)
        assertEquals(ProtocolType.TROJAN, profile?.protocol)
        assertEquals("198.51.100.3", profile?.serverAddress)
        assertEquals(443, profile?.serverPort)
        assertEquals("secretpassword123", profile?.password)
        assertEquals(SecurityType.TLS, profile?.security)
        assertEquals(TransportType.WS, profile?.transport)
        assertEquals("my-sni.com", profile?.sni)
        assertEquals("/trojan-path", profile?.path)
        assertEquals("Helsinki Trojan", profile?.name)
    }

    @Test
    fun testParseShadowsocksSIP002() {
        val link = "ss://MjAyMi1ibGFrZTMtYWVzLTEyOC1nY206cGFzc3dvcmQxMjM=@198.51.100.4:8388#Stockholm%20SS"
        val profile = ShareLinkParser.parseSingleLink(link)

        assertNotNull(profile)
        assertEquals(ProtocolType.SHADOWSOCKS, profile?.protocol)
        assertEquals("198.51.100.4", profile?.serverAddress)
        assertEquals(8388, profile?.serverPort)
        assertEquals("2022-blake3-aes-128-gcm", profile?.cipherMethod)
        assertEquals("password123", profile?.password)
        assertEquals("Stockholm SS", profile?.name)
    }

    @Test
    fun testParseHysteria2() {
        val link = "hysteria2://myauthpass@198.51.100.5:443?sni=fast-hy2.com&insecure=1#Tokyo%20Hy2"
        val profile = ShareLinkParser.parseSingleLink(link)

        assertNotNull(profile)
        assertEquals(ProtocolType.HYSTERIA2, profile?.protocol)
        assertEquals("198.51.100.5", profile?.serverAddress)
        assertEquals(443, profile?.serverPort)
        assertEquals("myauthpass", profile?.password)
        assertEquals("fast-hy2.com", profile?.sni)
        assertTrue(profile?.allowInsecure == true)
        assertEquals("Tokyo Hy2", profile?.name)
    }

    @Test
    fun testParseBulkMultipleLinks() {
        val multiline = """
            vless://uuid-1@1.1.1.1:443?security=tls#Server1
            # A commented line
            trojan://pass-2@2.2.2.2:443#Server2
            ss://YWVzLTEyOC1nY206cGFzczEyMw==@3.3.3.3:8388#Server3
        """.trimIndent()

        val list = ShareLinkParser.parse(multiline)
        assertEquals(3, list.size)
        assertEquals("Server1", list[0].name)
        assertEquals("Server2", list[1].name)
        assertEquals("Server3", list[2].name)
    }

    @Test
    fun testRoundtripVless() {
        val original = ShareLinkParser.parseSingleLink(
            "vless://7f5241f3-3a6d-4952-ba64-586745103a89@198.51.100.1:443?security=reality&sni=yahoo.com&pbk=pubkey123&sid=sid123&type=grpc#Zurich"
        )
        assertNotNull(original)
        val generated = ShareLinkParser.generateVless(original!!)
        val reParsed = ShareLinkParser.parseSingleLink(generated)

        assertNotNull(reParsed)
        assertEquals(original.serverAddress, reParsed?.serverAddress)
        assertEquals(original.serverPort, reParsed?.serverPort)
        assertEquals(original.uuid, reParsed?.uuid)
        assertEquals(original.security, reParsed?.security)
        assertEquals(original.publicKey, reParsed?.publicKey)
        assertEquals(original.name, reParsed?.name)
    }

    @Test
    fun testParseUrlsWithTrailingSlashBeforeQuery_PreservesCustomPortsAndPlusChars() {
        val vless = ShareLinkParser.parseSingleLink(
            "vless://7f5241f3-3a6d-4952-ba64-586745103a89@cdn.example.com:2083/?type=ws&security=tls&host=edge.cdn.com&path=%2Fws#WS2083"
        )
        assertNotNull(vless)
        assertEquals("cdn.example.com", vless?.serverAddress)
        assertEquals(2083, vless?.serverPort)
        assertEquals("edge.cdn.com", vless?.host)

        val trojan = ShareLinkParser.parseSingleLink(
            "trojan://p%40ss+word@tr.example.com:2053/?security=tls&sni=tr.example.com#Trojan2053"
        )
        assertNotNull(trojan)
        assertEquals(2053, trojan?.serverPort)
        assertEquals("p@ss+word", trojan?.password)

        val hy2 = ShareLinkParser.parseSingleLink(
            "hy2://secret+token@hy.example.com:8443/?sni=hy.example.com&obfs=salamander&obfs-password=sal#Hy8443"
        )
        assertNotNull(hy2)
        assertEquals(8443, hy2?.serverPort)
        assertEquals("secret+token", hy2?.password)
        assertEquals(listOf("h3"), hy2?.alpn)

        val ss = ShareLinkParser.parseSingleLink(
            "ss://YWVzLTEyOC1nY206cGFzczEyMw==@ss.example.com:12345/?plugin=v2ray-plugin#SS12345"
        )
        assertNotNull(ss)
        assertEquals(12345, ss?.serverPort)
        assertEquals("aes-128-gcm", ss?.cipherMethod)
        assertEquals("pass123", ss?.password)
    }

    @Test
    fun testParseVmessWithFragment_SsPlugin_AndRawXrayJson() {
        val sampleJson = org.json.JSONObject().apply {
            put("v", "2")
            put("ps", "")
            put("add", "vm.example.com")
            put("port", 443)
            put("id", "f2915a9d-2f41-4040-9aa2-6fa79fe1a3c9")
            put("net", "ws")
            put("tls", "tls")
            put("fp", "none")
        }
        val encoded = android.util.Base64.encodeToString(
            sampleJson.toString().toByteArray(java.nio.charset.StandardCharsets.UTF_8),
            android.util.Base64.NO_WRAP
        )
        val vmess = ShareLinkParser.parseSingleLink("vmess://$encoded#Custom%20VMess")
        assertNotNull(vmess)
        assertEquals("Custom VMess", vmess?.name)
        assertEquals("", vmess?.fingerprint)

        val ssPlugin = ShareLinkParser.parseSingleLink(
            "ss://YWVzLTEyOC1nY206cGFzczEyMw==@ss-ws.example.com:443?plugin=v2ray-plugin%3Bmode%3Dwebsocket%3Btls%3Bhost%3Dcdn.ss.example.com%3Bpath%3D%2Fws#SSPlugin"
        )
        assertNotNull(ssPlugin)
        assertEquals(TransportType.WS, ssPlugin?.transport)
        assertEquals(SecurityType.TLS, ssPlugin?.security)
        assertEquals("cdn.ss.example.com", ssPlugin?.host)
        assertEquals("/ws", ssPlugin?.path)

        val rawXrayJson = """
            {
              "outbounds": [
                { "tag": "direct", "protocol": "freedom" },
                {
                  "tag": "Imported Reality JSON",
                  "protocol": "vless",
                  "settings": {
                    "vnext": [{
                      "address": "198.51.100.55",
                      "port": 443,
                      "users": [{ "id": "7f5241f3-3a6d-4952-ba64-586745103a89", "flow": "xtls-rprx-vision" }]
                    }]
                  },
                  "streamSettings": {
                    "network": "tcp",
                    "security": "reality",
                    "realitySettings": {
                      "serverName": "www.apple.com",
                      "publicKey": "json-pbk",
                      "shortId": "abcd",
                      "fingerprint": "chrome"
                    }
                  }
                }
              ]
            }
        """.trimIndent()
        val jsonProfiles = ShareLinkParser.parse(rawXrayJson)
        assertEquals(1, jsonProfiles.size)
        assertEquals("Imported Reality JSON", jsonProfiles[0].name)
        assertEquals("198.51.100.55", jsonProfiles[0].serverAddress)
        assertEquals(SecurityType.REALITY, jsonProfiles[0].security)
        assertEquals("json-pbk", jsonProfiles[0].publicKey)
    }

    @Test
    fun testParseVless_InvisibleChars_CdnSecurityInference_GrpcPath_AndIpv6Generate() {
        // Invisible zero-width spaces / BOM / RTL marks must not break VLESS parsing
        val dirtyLink = "\uFEFF\u200Bvless://7f5241f3-3a6d-4952-ba64-586745103a89@cdn.example.com:2083?type=ws&host=edge.cdn.com&path=/ws#CDN%20AutoTLS\u200E"
        val cdnProfile = ShareLinkParser.parseSingleLink(dirtyLink)
        assertNotNull(cdnProfile)
        assertEquals("cdn.example.com", cdnProfile?.serverAddress)
        assertEquals(2083, cdnProfile?.serverPort)
        assertEquals(SecurityType.TLS, cdnProfile?.security)
        assertEquals("edge.cdn.com", cdnProfile?.host)

        // Plain port 80 without security= stays SecurityType.NONE
        val plain80 = ShareLinkParser.parseSingleLink(
            "vless://7f5241f3-3a6d-4952-ba64-586745103a89@198.51.100.5:80?type=ws&path=/ws#Plain80"
        )
        assertNotNull(plain80)
        assertEquals(SecurityType.NONE, plain80?.security)

        // Missing security= with pbk= infers REALITY
        val inferredReality = ShareLinkParser.parseSingleLink(
            "vless://7f5241f3-3a6d-4952-ba64-586745103a89@198.51.100.6:443?pbk=testPubKey&sni=www.cloudflare.com#AutoReality"
        )
        assertNotNull(inferredReality)
        assertEquals(SecurityType.REALITY, inferredReality?.security)

        // gRPC using path= fallback sets serviceName
        val grpcPathFallback = ShareLinkParser.parseSingleLink(
            "vless://7f5241f3-3a6d-4952-ba64-586745103a89@198.51.100.7:443?type=grpc&security=tls&path=myGrpcService#GrpcPath"
        )
        assertNotNull(grpcPathFallback)
        assertEquals("myGrpcService", grpcPathFallback?.serviceName)

        // IPv6 host bracket preservation
        val ipv6Vless = ShareLinkParser.parseSingleLink(
            "vless://7f5241f3-3a6d-4952-ba64-586745103a89@[2001:db8::1]:443?security=tls&sni=v6.example.com#V6"
        )
        assertNotNull(ipv6Vless)
        val generatedV6 = ShareLinkParser.generateVless(ipv6Vless!!)
        assertTrue(generatedV6.contains("@[2001:db8::1]:443"))
    }

    @Test
    fun testParseVlessAndTrojan_DoesNotPolluteHostOrForceFingerprint_CaseInsensitiveAllowInsecure() {
        val realityVless = ShareLinkParser.parseSingleLink(
            "vless://7f5241f3-3a6d-4952-ba64-586745103a89@198.51.100.8:443?security=reality&sni=www.bing.com&pbk=pubkey&type=xhttp&path=%2Fxh#CleanReality"
        )
        assertNotNull(realityVless)
        assertEquals("", realityVless?.host)
        assertEquals("", realityVless?.fingerprint)
        assertEquals(TransportType.SPLIT_HTTP, realityVless?.transport)

        val trojanTls = ShareLinkParser.parseSingleLink(
            "trojan://pass123@tr.example.org:443?security=tls&sni=tr.example.org&type=ws&path=%2Ftr&allowinsecure=true#TrClean"
        )
        assertNotNull(trojanTls)
        assertEquals("", trojanTls?.host)
        assertEquals("", trojanTls?.fingerprint)
        assertTrue(trojanTls?.allowInsecure == true)

        val trojanRoundtrip = ShareLinkParser.generateTrojan(trojanTls!!)
        assertTrue(trojanRoundtrip.contains("allowInsecure=1"))
        val reParsed = ShareLinkParser.parseSingleLink(trojanRoundtrip)
        assertEquals(TransportType.WS, reParsed?.transport)
        assertTrue(reParsed?.allowInsecure == true)
    }

    @Test
    fun testParseCaseInsensitiveParams_GrpcSlashTrim_VmessMulti_AndShadowsocksSimpleObfs() {
        val vlessCase = ShareLinkParser.parseSingleLink(
            "vless://7f5241f3-3a6d-4952-ba64-586745103a89@edge.example.com:443?Security=REALITY&Type=gRPC&ServiceName=%2FmyGrpcSvc&PBK=pbkKey&SID=abcd&SNI=www.apple.com#CaseTest"
        )
        assertNotNull(vlessCase)
        assertEquals(SecurityType.REALITY, vlessCase?.security)
        assertEquals(TransportType.GRPC, vlessCase?.transport)
        assertEquals("myGrpcSvc", vlessCase?.serviceName)
        assertEquals("pbkKey", vlessCase?.publicKey)
        assertEquals("abcd", vlessCase?.shortId)
        assertEquals("www.apple.com", vlessCase?.sni)

        val vmessJson = org.json.JSONObject().apply {
            put("v", "2")
            put("ps", "VMess gRPC Multi")
            put("add", "vm-grpc.example.com")
            put("port", 443)
            put("id", "f2915a9d-2f41-4040-9aa2-6fa79fe1a3c9")
            put("scy", "")
            put("net", "grpc")
            put("type", "multi")
            put("path", "/vmSvc")
            put("tls", "tls")
        }
        val vmEncoded = android.util.Base64.encodeToString(
            vmessJson.toString().toByteArray(java.nio.charset.StandardCharsets.UTF_8),
            android.util.Base64.NO_WRAP
        )
        val vmessParsed = ShareLinkParser.parseSingleLink("vmess://$vmEncoded")
        assertNotNull(vmessParsed)
        assertEquals("auto", vmessParsed?.cipherMethod)
        assertEquals("vmSvc", vmessParsed?.serviceName)
        assertEquals("multi", vmessParsed?.kcpHeaderType)

        val ssObfs = ShareLinkParser.parseSingleLink(
            "ss://YWVzLTEyOC1nY206cGFzczEyMw==@ss-obfs.example.com:8388?plugin=obfs-local%3Bobfs%3Dhttp%3Bobfs-host%3Dcdn.obfs.org%3Bobfs-uri%3D%2Ffast#SSObfs"
        )
        assertNotNull(ssObfs)
        assertEquals("cdn.obfs.org", ssObfs?.host)
        assertEquals("/fast", ssObfs?.path)
        // Preserve the imported SIP002 URI verbatim; obfs parameters are parsed
        // into host/path above and are not rewritten into unrelated KCP fields.
        assertTrue(ssObfs?.rawShareLink?.contains("plugin=obfs-local") == true)
    }
}
