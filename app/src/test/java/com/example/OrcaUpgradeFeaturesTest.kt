package com.example

import com.example.core.config.ConfigBuilder
import com.example.data.preferences.TrafficUsageSnapshot
import com.example.data.preferences.accumulateTrafficUsage
import com.example.data.subscription.SubscriptionSyncManager
import com.example.model.Profile
import com.example.model.ProtocolType
import com.example.model.SecurityType
import com.example.model.TransportType
import com.example.util.CountryDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrcaUpgradeFeaturesTest {

    @Test
    fun accumulateTrafficUsage_handlesSameDayMidnightRolloverAndMonthBoundary() {
        val initial = TrafficUsageSnapshot(
            dailyDate = "2026-11-22",
            dailyUploadBytes = 1_000L,
            dailyDownloadBytes = 4_000L,
            monthlyMonth = "2026-11",
            monthlyUploadBytes = 10_000L,
            monthlyDownloadBytes = 50_000L
        )

        // Same day update accumulates both daily and monthly totals
        val sameDay = accumulateTrafficUsage(
            snapshot = initial,
            deltaUp = 500L,
            deltaDown = 2_500L,
            currentDate = "2026-11-22",
            currentMonth = "2026-11"
        )
        assertEquals(1_500L, sameDay.dailyUploadBytes)
        assertEquals(6_500L, sameDay.dailyDownloadBytes)
        assertEquals(10_500L, sameDay.monthlyUploadBytes)
        assertEquals(52_500L, sameDay.monthlyDownloadBytes)

        // Midnight rollover in the same month resets daily counters but preserves monthly accumulator
        val nextDay = accumulateTrafficUsage(
            snapshot = sameDay,
            deltaUp = 200L,
            deltaDown = 800L,
            currentDate = "2026-11-23",
            currentMonth = "2026-11"
        )
        assertEquals("2026-11-23", nextDay.dailyDate)
        assertEquals(200L, nextDay.dailyUploadBytes)
        assertEquals(800L, nextDay.dailyDownloadBytes)
        assertEquals(10_700L, nextDay.monthlyUploadBytes)
        assertEquals(53_300L, nextDay.monthlyDownloadBytes)

        // Month boundary resets both daily and monthly counters cleanly
        val nextMonth = accumulateTrafficUsage(
            snapshot = nextDay,
            deltaUp = 100L,
            deltaDown = 400L,
            currentDate = "2026-12-01",
            currentMonth = "2026-12"
        )
        assertEquals("2026-12-01", nextMonth.dailyDate)
        assertEquals(100L, nextMonth.dailyUploadBytes)
        assertEquals(400L, nextMonth.dailyDownloadBytes)
        assertEquals("2026-12", nextMonth.monthlyMonth)
        assertEquals(100L, nextMonth.monthlyUploadBytes)
        assertEquals(400L, nextMonth.monthlyDownloadBytes)
    }

    @Test
    fun supportsMux_enforcesProtocolAndTransportCompatibilityGuards() {
        val base = Profile(
            id = "p1",
            name = "Test",
            serverAddress = "198.51.100.10",
            serverPort = 443,
            protocol = ProtocolType.VMESS,
            transport = TransportType.WS,
            security = SecurityType.TLS
        )
        assertTrue(ConfigBuilder.supportsMux(base))
        assertTrue(ConfigBuilder.supportsMux(base.copy(protocol = ProtocolType.TROJAN, transport = TransportType.TCP)))

        assertFalse(ConfigBuilder.supportsMux(base.copy(protocol = ProtocolType.VLESS, security = SecurityType.REALITY)))
        assertFalse(ConfigBuilder.supportsMux(base.copy(protocol = ProtocolType.VLESS, flow = "xtls-rprx-vision")))
        assertFalse(ConfigBuilder.supportsMux(base.copy(protocol = ProtocolType.VLESS, transport = TransportType.SPLIT_HTTP)))
        assertFalse(ConfigBuilder.supportsMux(base.copy(protocol = ProtocolType.VLESS, transport = TransportType.GRPC)))
        assertFalse(ConfigBuilder.supportsMux(base.copy(protocol = ProtocolType.HYSTERIA2)))
        assertFalse(ConfigBuilder.supportsMux(base.copy(protocol = ProtocolType.WIREGUARD)))
        assertFalse(ConfigBuilder.supportsMux(base.copy(protocol = ProtocolType.TUIC)))
        assertFalse(ConfigBuilder.supportsMux(base.copy(protocol = ProtocolType.SOCKS)))
    }

    @Test
    fun isTcpProbeCandidate_skipsUdpProtocolsAndTransports() {
        val vlessWs = Profile(id = "1", name = "A", serverAddress = "a.com", serverPort = 443, protocol = ProtocolType.VLESS, transport = TransportType.WS)
        val trojanTcp = Profile(id = "2", name = "B", serverAddress = "b.com", serverPort = 443, protocol = ProtocolType.TROJAN, transport = TransportType.TCP)
        val hy2 = Profile(id = "3", name = "C", serverAddress = "c.com", serverPort = 443, protocol = ProtocolType.HYSTERIA2)
        val wg = Profile(id = "4", name = "D", serverAddress = "d.com", serverPort = 51820, protocol = ProtocolType.WIREGUARD)
        val tuic = Profile(id = "5", name = "E", serverAddress = "e.com", serverPort = 443, protocol = ProtocolType.TUIC)
        val mkcp = Profile(id = "6", name = "F", serverAddress = "f.com", serverPort = 443, protocol = ProtocolType.VMESS, transport = TransportType.MKCP)
        val quic = Profile(id = "7", name = "G", serverAddress = "g.com", serverPort = 443, protocol = ProtocolType.VMESS, transport = TransportType.QUIC)

        assertTrue(SubscriptionSyncManager.isTcpProbeCandidate(vlessWs))
        assertTrue(SubscriptionSyncManager.isTcpProbeCandidate(trojanTcp))
        assertFalse(SubscriptionSyncManager.isTcpProbeCandidate(hy2))
        assertFalse(SubscriptionSyncManager.isTcpProbeCandidate(wg))
        assertFalse(SubscriptionSyncManager.isTcpProbeCandidate(tuic))
        assertFalse(SubscriptionSyncManager.isTcpProbeCandidate(mkcp))
        assertFalse(SubscriptionSyncManager.isTcpProbeCandidate(quic))
    }

    @Test
    fun countryDetector_groupsKnownAndUnknownNodes() {
        val de = CountryDetector.detectFlagAndCode("Frankfurt CDN-01", "de.example.org")
        assertEquals("🇩🇪", de.first)
        assertEquals("DE", de.second)

        val unknown = CountryDetector.detectFlagAndCode("Custom Edge 09", "edge09.example.net")
        assertEquals("🌐", unknown.first)
        assertEquals("UN", unknown.second)
    }

    @Test
    fun geoAssetManager_resolveMirrorUrls_fixesBroken404AndProvidesCdnFallback() {
        val iranUrls = com.example.core.xray.GeoAssetManager.resolveMirrorUrls(
            com.example.core.xray.GeoMirrorSource.IRAN_RULES
        )
        val geoipUrls = iranUrls["geoip.dat"].orEmpty()
        val geositeUrls = iranUrls["geosite.dat"].orEmpty()
        assertFalse(iranUrls.containsKey("geoip-cn.dat"))
        assertTrue(geoipUrls.any { it.contains("chocolate4u/Iran-v2ray-rules") })
        assertTrue(geoipUrls.any { it.contains("cdn.jsdelivr.net/gh/chocolate4u/Iran-v2ray-rules@release/") })
        assertTrue(geositeUrls.any { it.contains("cdn.jsdelivr.net/gh/chocolate4u/Iran-v2ray-rules@release/") })

        val globalUrls = com.example.core.xray.GeoAssetManager.resolveMirrorUrls(
            com.example.core.xray.GeoMirrorSource.GLOBAL_RULES
        )
        assertTrue(globalUrls["geoip.dat"].orEmpty().any { it.contains("Loyalsoldier/v2ray-rules-dat") })
        assertTrue(globalUrls["geoip-only-cn-private.dat"].orEmpty().any { it.contains("cdn.jsdelivr.net") })

        val customUrls = com.example.core.xray.GeoAssetManager.resolveMirrorUrls(
            com.example.core.xray.GeoMirrorSource.CUSTOM,
            customGeoIpUrl = "https://mirror.example.com/geoip.dat",
            customGeoSiteUrl = "https://mirror.example.com/geosite.dat"
        )
        assertEquals(listOf("https://mirror.example.com/geoip.dat"), customUrls["geoip.dat"])
        assertEquals(listOf("https://mirror.example.com/geosite.dat"), customUrls["geosite.dat"])
    }
}
