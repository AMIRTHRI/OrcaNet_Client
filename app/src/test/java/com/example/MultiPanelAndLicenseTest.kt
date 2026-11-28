package com.example

import com.example.data.license.IssuedLicenseEntity
import com.example.data.license.LicenseManager
import com.example.data.panel.PanelApiClient
import com.example.data.panel.PanelType
import com.example.data.telegram.TelegramBotManager
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiPanelAndLicenseTest {

    @Test
    fun `short license code follows expected ORCA-XXXX-XXXX format`() {
        val code = LicenseManager.generateShortCode()
        assertTrue(LicenseManager.isCloudShortCode(code))
        assertTrue(Regex("^ORCA-[A-Z0-9]{4}-[A-Z0-9]{4}$").matches(code))
    }

    @Test
    fun `portable ORCA1 license key encode and decode roundtrip succeeds`() {
        val code = "ORCA-ABCD-2345"
        val futureExpire = System.currentTimeMillis() + 30L * 86400_000L
        val key = LicenseManager.encodePortableKey(
            code = code,
            title = "VIP Plan",
            grantType = IssuedLicenseEntity.GRANT_SUBSCRIPTION,
            payload = "https://sub.example.test/sub/abc123",
            panelName = "Main Panel",
            panelUsername = "user_01",
            trafficLimitBytes = 50L * 1024L * 1024L * 1024L,
            durationDays = 30,
            expireAtMs = futureExpire,
            maxDevices = 3
        )

        assertTrue(LicenseManager.isPortableKey(key))
        val decoded = LicenseManager.decodePortableKey(key).getOrThrow()
        assertEquals(code, decoded.code)
        assertEquals("VIP Plan", decoded.title)
        assertEquals("https://sub.example.test/sub/abc123", decoded.payload)
        assertEquals("Main Panel", decoded.panelName)
        assertEquals("user_01", decoded.panelUsername)
        assertEquals(3, decoded.maxDevices)
        assertEquals(30, decoded.durationDays)
        assertEquals(futureExpire, decoded.expireAtMs)
    }

    @Test
    fun `portable ORCA1 key rejects tampered content and expired keys`() {
        val futureExpire = System.currentTimeMillis() + 10L * 86400_000L
        val validKey = LicenseManager.encodePortableKey(
            code = "ORCA-TEST-9999",
            title = "Plan",
            grantType = IssuedLicenseEntity.GRANT_SUBSCRIPTION,
            payload = "https://sub.example.test/token",
            expireAtMs = futureExpire,
            maxDevices = 2
        )

        val tamperedKey = validKey.dropLast(4) + "AAAA"
        assertTrue(LicenseManager.decodePortableKey(tamperedKey).isFailure)

        val expiredKey = LicenseManager.encodePortableKey(
            code = "ORCA-EXP1-0001",
            title = "Expired",
            grantType = IssuedLicenseEntity.GRANT_SUBSCRIPTION,
            payload = "https://sub.example.test/expired",
            expireAtMs = System.currentTimeMillis() - 60_000L,
            maxDevices = 1
        )
        assertTrue(LicenseManager.decodePortableKey(expiredKey).isFailure)
    }

    @Test
    fun `bulk panel text parser extracts pasarguard rebecca youpanel sanaei and alireza`() {
        val sampleBulkText = """
            پنل اصلی پاسارگاد :
            https://pas1.example.test:8000/dashboard/
            یوزر نیم:
            demo_pas_admin
            پسورد :
            DemoPass1!

            پنل you panel :
            https://yp.example.test:2053/dashboard/
            یوزرنیم :
            demo_yp_user
            پسورد :
            DemoPass2!

            پنل ربکا :
            https://reb.example.test/dashboard/
            یوزرنیم:
            demo_reb
            پسورد :
            DemoPass3!

            پنل سنایی :
            https://sana.example.test:54321/
            username: demo_sana
            password: DemoPass4!

            پنل علیرضا :
            https://ali.example.test:2087/
            user: demo_ali
            pass: DemoPass5!
        """.trimIndent()

        val parsed = PanelApiClient.parseBulkPanelsText(sampleBulkText)
        assertEquals(5, parsed.size)
        assertEquals(PanelType.PASARGUARD, parsed[0].resolvedType())
        assertEquals("demo_pas_admin", parsed[0].username)
        assertEquals("DemoPass1!", parsed[0].secret)

        assertEquals(PanelType.YOUPANEL, parsed[1].resolvedType())
        assertEquals("demo_yp_user", parsed[1].username)

        assertEquals(PanelType.REBECCA, parsed[2].resolvedType())
        assertEquals(PanelType.SANAEI_3XUI, parsed[3].resolvedType())
        assertEquals(PanelType.ALIREZA_XUI, parsed[4].resolvedType())
    }

    @Test
    fun `marzban and pasarguard user json parser extracts devices sub url and traffic`() {
        val usersArray = JSONArray().put(
            JSONObject().apply {
                put("username", "ali_vip")
                put("status", "active")
                put("used_traffic", 1073741824L)
                put("data_limit", 53687091200L)
                put("expire", 1800000000L)
                put("subscription_url", "/sub/token123")
                put("note", "plan maxDevices=3")
                put("links", JSONArray().put("vless://uuid@host.example.test:443#ali"))
            }
        )
        val root = JSONObject().put("users", usersArray)

        val apiClient = PanelApiClient()
        val parsed = apiClient.parseMarzbanUsers(
            root = root,
            origin = "https://panel.example.test:8000",
            subBaseOverride = ""
        )
        assertEquals(1, parsed.size)
        assertEquals("ali_vip", parsed[0].username)
        assertEquals(3, parsed[0].maxDevices)
        assertEquals("https://panel.example.test:8000/sub/token123", parsed[0].subscriptionUrl)
        assertEquals(1, parsed[0].links.size)
    }

    @Test
    fun `telegram chat id parser handles mixed delimiters safely`() {
        val ids = TelegramBotManager.parseAllowedChatIds("123456789, 987654321\n-10011223344; invalid")
        assertEquals(setOf(123456789L, 987654321L, -10011223344L), ids)
        assertFalse(ids.isEmpty())
    }

    @Test
    fun `panel candidateBases preserves secret subpaths while stripping SPA dashboard suffixes`() {
        val apiClient = PanelApiClient()
        val xuiSubpathPanel = com.example.data.panel.PanelAccountEntity(
            name = "Sanaei Secret Path",
            panelType = PanelType.SANAEI_3XUI.name,
            baseUrl = "https://panel.example.test:2053/mysecret/panel/inbounds",
            webBasePath = ""
        )
        val bases = apiClient.candidateBases(xuiSubpathPanel)
        assertTrue(bases.contains("https://panel.example.test:2053/mysecret"))
        assertTrue(bases.contains("https://panel.example.test:2053"))

        val explicitOverridePanel = com.example.data.panel.PanelAccountEntity(
            name = "Marzban Sub",
            panelType = PanelType.MARZBAN.name,
            baseUrl = "https://marz.example.test:8000/dashboard/",
            webBasePath = "/subadmin"
        )
        val mBases = apiClient.candidateBases(explicitOverridePanel)
        assertEquals("https://marz.example.test:8000/subadmin", mBases.first())
        assertTrue(mBases.contains("https://marz.example.test:8000"))
    }

    @Test
    fun `buildXuiShareLink emits valid links for xhttp reality vmess and shadowsocks`() {
        val apiClient = PanelApiClient()
        val xhttpStream = JSONObject(
            """
            {
              "network": "xhttp",
              "security": "reality",
              "xhttpSettings": { "path": "/split", "host": "cdn.example.test", "mode": "packet-up" },
              "realitySettings": {
                "serverNames": ["www.microsoft.com"],
                "shortIds": ["1a2b"],
                "settings": { "publicKey": "pbk_xhttp", "fingerprint": "firefox" }
              }
            }
            """.trimIndent()
        )
        val vlessLink = apiClient.buildXuiShareLink(
            protocol = "vless",
            uuidOrPass = "7f5241f3-3a6d-4952-ba64-586745103a89",
            host = "edge.example.test",
            port = 443,
            remark = "XhttpUser",
            network = "xhttp",
            security = "reality",
            streamJson = xhttpStream,
            flow = ""
        )
        assertTrue(vlessLink!!.startsWith("vless://"))
        assertTrue(vlessLink.contains("type=xhttp"))
        assertTrue(vlessLink.contains("mode=packet-up"))
        assertTrue(vlessLink.contains("pbk=pbk_xhttp"))
        assertTrue(vlessLink.contains("fp=firefox"))

        val vmessStream = JSONObject(
            """
            {
              "network": "ws",
              "security": "tls",
              "wsSettings": { "path": "/ws", "host": "vm.example.test" },
              "tlsSettings": { "serverName": "vm.example.test", "alpn": ["http/1.1"] }
            }
            """.trimIndent()
        )
        val vmessLink = apiClient.buildXuiShareLink(
            protocol = "vmess",
            uuidOrPass = "7f5241f3-3a6d-4952-ba64-586745103a89",
            host = "198.51.100.1",
            port = 443,
            remark = "VmUser",
            network = "ws",
            security = "tls",
            streamJson = vmessStream,
            flow = ""
        )
        assertTrue(vmessLink!!.startsWith("vmess://"))
        val parsedVm = com.example.data.parser.ShareLinkParser.parseSingleLink(vmessLink)
        assertEquals(com.example.model.ProtocolType.VMESS, parsedVm?.protocol)
        assertEquals("vm.example.test", parsedVm?.host)

        val ssLink = apiClient.buildXuiShareLink(
            protocol = "shadowsocks",
            uuidOrPass = "userpass",
            host = "ss.example.test",
            port = 8388,
            remark = "SsUser",
            network = "tcp",
            security = "none",
            streamJson = JSONObject(),
            flow = "",
            inboundSettingsJson = JSONObject().put("method", "chacha20-ietf-poly1305")
        )
        assertTrue(ssLink!!.startsWith("ss://"))
        val parsedSs = com.example.data.parser.ShareLinkParser.parseSingleLink(ssLink)
        assertEquals(com.example.model.ProtocolType.SHADOWSOCKS, parsedSs?.protocol)
        assertEquals("userpass", parsedSs?.password)
    }
}
