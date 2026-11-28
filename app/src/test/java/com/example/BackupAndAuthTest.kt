package com.example

import com.example.data.local.ProxyServer
import com.example.model.Profile
import com.example.model.ProtocolType
import com.example.ui.auth.formatFriendlyAuthError
import com.example.ui.auth.sanitizeAuthDetail
import com.example.ui.tools.buildBackupJson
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
class BackupAndAuthTest {

    @Test
    fun testFormatFriendlyAuthError_detectsAll403AndHtmlVariants() {
        val raw403Variants = listOf(
            "An internal error has occurred. [ 403 ]",
            "HTTP 403 Forbidden",
            "<!DOCTYPE html><html><title>Error 403 (Forbidden)!!1</title><body>Access Denied</body></html>",
            "JSON conversion failed from response code 403",
            "access_denied by server",
            "API_KEY_ANDROID_APP_BLOCKED"
        )

        raw403Variants.forEach { raw ->
            val msgDirectEn = formatFriendlyAuthError(raw, isPersian = false, errorCode = "ERROR_INTERNAL", isVpnConnected = false)
            assertTrue("Expected offline VPN guidance for '$raw': $msgDirectEn", msgDirectEn.contains("Continue Offline"))
            assertTrue("Expected code preserved in '$msgDirectEn'", msgDirectEn.contains("ERROR_INTERNAL"))
            assertFalse("Expected HTML stripped from '$msgDirectEn'", msgDirectEn.contains("<html>"))

            val msgVpnEn = formatFriendlyAuthError(raw, isPersian = false, isVpnConnected = true)
            assertTrue("Expected VPN exit switch guidance for '$raw': $msgVpnEn", msgVpnEn.contains("even with VPN connected"))

            val msgFa = formatFriendlyAuthError(raw, isPersian = true, isVpnConnected = false)
            assertTrue("Expected Persian 403 guidance for '$raw': $msgFa", msgFa.contains("403"))
        }
    }

    @Test
    fun testFormatFriendlyAuthError_sha1AndNetworkErrorsAndSanitize() {
        val shaErr = formatFriendlyAuthError("10: DEVELOPER_ERROR", isPersian = false)
        assertTrue(shaErr.contains("SHA-1"))

        val netErr = formatFriendlyAuthError("Unable to resolve host identitytoolkit.googleapis.com", isPersian = false)
        assertTrue(netErr.contains("Network unreachable"))

        val sanitized = sanitizeAuthDetail("<b>Error</b>   403\n\tForbidden", "403")
        assertEquals("403 • Error 403 Forbidden", sanitized)
    }

    @Test
    fun testBuildBackupJson_escapesSpecialCharactersAndIncludesShareLinks() {
        val profiles = listOf(
            Profile(
                id = "p1",
                name = "Node \"Alpha\"\nBerlin",
                serverAddress = "de.example.com",
                serverPort = 443,
                protocol = ProtocolType.VLESS,
                uuid = "11111111-1111-1111-1111-111111111111"
            )
        )
        val proxies = listOf(
            ProxyServer(
                id = 1,
                name = "HTTP \"Local\"\tProxy",
                host = "10.0.0.5",
                port = 8080,
                protocol = "HTTP",
                authEnabled = true,
                username = "u\"1",
                password = "p\\2",
                notes = "line1\nline2"
            )
        )

        val jsonText = buildBackupJson(profiles, proxies)
        val root = JSONObject(jsonText)
        assertEquals(2, root.getInt("version"))

        val profObj = root.getJSONArray("profiles").getJSONObject(0)
        assertEquals("Node \"Alpha\"\nBerlin", profObj.getString("name"))
        assertTrue(profObj.getString("shareLink").startsWith("vless://"))

        val proxyObj = root.getJSONArray("proxies").getJSONObject(0)
        assertEquals("u\"1", proxyObj.getString("username"))
        assertEquals("p\\2", proxyObj.getString("password"))
        assertEquals("line1\nline2", proxyObj.getString("notes"))
    }
}
