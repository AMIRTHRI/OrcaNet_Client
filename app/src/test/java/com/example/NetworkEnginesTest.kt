package com.example

import com.example.core.network.NetworkDiagnosticEngine
import com.example.core.network.SpeedTestEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NetworkEnginesTest {

    @Test
    fun testSpeedBenchmarkMath_PingJitterAndMbps() {
        val (avg, jitter) = SpeedTestEngine.computeAverageAndJitter(listOf(40L, 50L, 45L, 55L))
        assertEquals(48, avg)
        assertEquals(8, jitter)

        val empty = SpeedTestEngine.computeAverageAndJitter(emptyList())
        assertEquals(0, empty.first)
        assertEquals(0, empty.second)

        // 2,500,000 bytes in 1,000 ms = 20.0 Mbps
        val mbps = SpeedTestEngine.calculateMbps(2_500_000L, 1_000L)
        assertEquals(20.0f, mbps, 0.05f)
        assertEquals(0f, SpeedTestEngine.calculateMbps(0L, 1_000L), 0.001f)
    }

    @Test
    fun testNetworkDiagnostic_ParseIpWhoIsJson() {
        val validJson = """
            {
              "ip": "185.199.108.153",
              "success": true,
              "country": "Germany",
              "city": "Frankfurt",
              "connection": {
                "asn": 24940,
                "isp": "Hetzner Online GmbH"
              }
            }
        """.trimIndent()

        val result = NetworkDiagnosticEngine.parseIpWhoIsJson(validJson)
        assertTrue(result.isSuccess)
        assertEquals("185.199.108.153", result.ip)
        assertTrue(result.locationAndIsp.contains("Frankfurt, Germany"))
        assertTrue(result.locationAndIsp.contains("AS24940 Hetzner Online GmbH"))

        val errorJson = """{"success": false, "message": "rate limited"}"""
        val errResult = NetworkDiagnosticEngine.parseIpWhoIsJson(errorJson)
        assertFalse(errResult.isSuccess)
    }

    @Test
    fun testNetworkDiagnostic_ParseCloudflareTrace() {
        val trace = """
            fl=21f402
            h=1.1.1.1
            ip=104.28.14.9
            ts=1732200000.123
            colo=FRA
            loc=DE
        """.trimIndent()
        val res = NetworkDiagnosticEngine.parseCloudflareTrace(trace, isProxyRouted = true)
        assertTrue(res.isSuccess)
        assertEquals("104.28.14.9", res.ip)
        assertTrue(res.locationAndIsp.contains("DE"))
        assertTrue(res.locationAndIsp.contains("FRA"))
    }

    @Test
    fun testOrcaProxySelector_routingTargetsGoogleFirebaseAndBypassesLocalhost() {
        assertTrue(com.example.core.network.OrcaProxySelector.shouldRouteHostThroughVpn("identitytoolkit.googleapis.com"))
        assertTrue(com.example.core.network.OrcaProxySelector.shouldRouteHostThroughVpn("firestore.googleapis.com"))
        assertTrue(com.example.core.network.OrcaProxySelector.shouldRouteHostThroughVpn("accounts.google.com"))
        assertTrue(com.example.core.network.OrcaProxySelector.shouldRouteHostThroughVpn("api.telegram.org"))
        assertTrue(com.example.core.network.OrcaProxySelector.shouldRouteHostThroughVpn("recaptcha.net"))

        assertFalse(com.example.core.network.OrcaProxySelector.shouldRouteHostThroughVpn("localhost"))
        assertFalse(com.example.core.network.OrcaProxySelector.shouldRouteHostThroughVpn("127.0.0.1"))
        assertFalse(com.example.core.network.OrcaProxySelector.shouldRouteHostThroughVpn("::1"))
        assertFalse(com.example.core.network.OrcaProxySelector.shouldRouteHostThroughVpn("example.com"))
        assertFalse(com.example.core.network.OrcaProxySelector.shouldRouteHostThroughVpn(""))
    }
}
